package com.ecomassistant.limits;

import com.ecomassistant.retrieval.FakeEmbeddingModel;
import com.ecomassistant.support.ResponsesStubs;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;


import static org.assertj.core.api.Assertions.assertThat;
import static com.ecomassistant.support.SearchRequests.jsonSearch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Rate-limit behaviour of {@code POST /api/v1/search}: a sixth search within a minute is a
 * 429 with {@code RATE_LIMITED} and a {@code Retry-After}; invalid requests consume no
 * quota; a rejected request makes no LLM, embedding or vector call; health is not limited.
 */
class SearchRateLimitingIntegrationTest extends AbstractSearchLimitIntegrationTest {

    @Autowired
    private FakeEmbeddingModel fakeEmbeddingModel;

    /** An admitted search ends with a model refusal (HTTP 422); only admission is under test here. */
    private void stubAdmittedSearch() {
        ResponsesStubs.stubRefusal(wireMock);
    }

    private static MockHttpServletRequestBuilder search(String client, String message) {
        return jsonSearch("message", message, "conversationId", java.util.UUID.randomUUID().toString()).header(ClientKeyResolver.X_FORWARDED_FOR, client);
    }

    @Test
    void sixthSearchInAMinuteReturns429RateLimited() throws Exception {
        stubAdmittedSearch();
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(search("203.0.113.1", "rain jacket")).andExpect(status().isUnprocessableEntity());
        }

        MvcResult result = mockMvc.perform(search("203.0.113.1", "rain jacket"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(jsonPath("$.message").exists())
                .andReturn();

        long retryAfter = Long.parseLong(result.getResponse().getHeader("Retry-After"));
        assertThat(retryAfter).isBetween(1L, 60L);
    }

    @Test
    void invalidRequestsConsumeNoQuota() throws Exception {
        stubAdmittedSearch();
        long embedBefore = fakeEmbeddingModel.getEmbedCount();
        for (int i = 0; i < 10; i++) {
            mockMvc.perform(search("203.0.113.2", "jacket <script>"))
                    .andExpect(status().isBadRequest());
        }

        for (int i = 0; i < 10; i++) {
            mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/search")
                            .header(ClientKeyResolver.X_FORWARDED_FOR, "203.0.113.2")
                            .contentType("application/json").content("{"))
                    .andExpect(status().isBadRequest());
        }
        assertThat(wireMock.getAllServeEvents()).isEmpty();
        assertThat(fakeEmbeddingModel.getEmbedCount()).isEqualTo(embedBefore);

        // Had the invalid requests consumed quota, the minute bucket would already be empty.
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(search("203.0.113.2", "rain jacket")).andExpect(status().isUnprocessableEntity());
        }
    }

    @Test
    void rejectedRequestMakesNoDownstreamCalls() throws Exception {
        stubAdmittedSearch();
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(search("203.0.113.3", "rain jacket")).andExpect(status().isUnprocessableEntity());
        }
        int serveEventsBefore = wireMock.getAllServeEvents().size();
        long embedBefore = fakeEmbeddingModel.getEmbedCount();

        mockMvc.perform(search("203.0.113.3", "rain jacket"))
                .andExpect(status().isTooManyRequests());

        assertThat(wireMock.getAllServeEvents()).hasSize(serveEventsBefore);
        assertThat(fakeEmbeddingModel.getEmbedCount()).isEqualTo(embedBefore);
        assertThat(wireMock.getAllServeEvents()).hasSize(5);
    }

    @Test
    void healthEndpointIsNotLimited() throws Exception {
        stubAdmittedSearch();
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(search("203.0.113.4", "rain jacket")).andExpect(status().isUnprocessableEntity());
        }
        mockMvc.perform(search("203.0.113.4", "rain jacket"))
                .andExpect(status().isTooManyRequests());

        mockMvc.perform(get("/api/v1/health")).andExpect(status().isOk());
    }
}
