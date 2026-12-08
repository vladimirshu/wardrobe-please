package com.ecomassistant.limits;

import com.ecomassistant.support.ResponsesStubs;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;


import static org.assertj.core.api.Assertions.assertThat;
import static com.ecomassistant.support.SearchRequests.jsonSearch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Daily-budget behaviour of {@code POST /api/v1/search}: with a budget of two searches a
 * third valid search is rejected with {@code DAILY_BUDGET_EXHAUSTED} and a
 * {@code Retry-After} until the next UTC midnight.
 */
class SearchDailyBudgetIntegrationTest extends AbstractSearchLimitIntegrationTest {

    @DynamicPropertySource
    static void lowBudget(DynamicPropertyRegistry registry) {
        registry.add("ecom.limits.daily-budget", () -> "2");
    }

    /** An admitted search ends with a model refusal (HTTP 422); only admission is under test here. */
    private void stubAdmittedSearch() {
        ResponsesStubs.stubRefusal(wireMock);
    }

    private static MockHttpServletRequestBuilder search(String client, String message) {
        return jsonSearch("message", message, "conversationId", java.util.UUID.randomUUID().toString()).header(ClientKeyResolver.X_FORWARDED_FOR, client);
    }

    @Test
    void thirdSearchExhaustsDailyBudget() throws Exception {
        stubAdmittedSearch();
        mockMvc.perform(search("203.0.113.9", "a")).andExpect(status().isBadRequest());
        mockMvc.perform(search("203.0.113.9", "rain jacket")).andExpect(status().isUnprocessableEntity());
        mockMvc.perform(search("203.0.113.9", "rain jacket")).andExpect(status().isUnprocessableEntity());

        MvcResult result = mockMvc.perform(search("203.0.113.9", "rain jacket"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("DAILY_BUDGET_EXHAUSTED"))
                .andExpect(jsonPath("$.message").exists())
                .andReturn();

        long retryAfter = Long.parseLong(result.getResponse().getHeader("Retry-After"));
        assertThat(retryAfter).isBetween(1L, 24 * 3600L);
    }
}
