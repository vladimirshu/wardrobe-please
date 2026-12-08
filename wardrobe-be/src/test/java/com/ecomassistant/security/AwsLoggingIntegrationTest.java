package com.ecomassistant.security;

import com.ecomassistant.limits.AbstractSearchLimitIntegrationTest;
import com.ecomassistant.support.ResponsesStubs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.ActiveProfiles;
import java.util.UUID;
import static com.ecomassistant.support.SearchRequests.jsonSearch;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The AWS profile must keep prompts, provider bodies and credentials out of the logs. */
@org.springframework.test.context.TestPropertySource(properties = {"spring.ai.vectorstore.qdrant.use-tls=false",
        "ecom.limits.per-minute=1000", "ecom.limits.per-hour=1000", "ecom.limits.daily-budget=1000"})
@ActiveProfiles("aws")
@ExtendWith(OutputCaptureExtension.class)
class AwsLoggingIntegrationTest extends AbstractSearchLimitIntegrationTest {
    private static final String PROMPT = "private-prompt-marker jacket";
    private static final String PAYLOAD = "private-provider-payload-marker";

    @Test
    void refusedSearchOmitsPrompt(CapturedOutput output) throws Exception {
        ResponsesStubs.stubRefusal(wireMock);
        mockMvc.perform(jsonSearch("message", PROMPT, "conversationId", UUID.randomUUID().toString()))
                .andExpect(status().isUnprocessableEntity());
        assertPrivate(output);
    }

    @ParameterizedTest
    @ValueSource(strings = {"empty", "schema", "malformed", "auth", "unavailable"})
    void failuresOmitPromptAndProviderBody(String failure, CapturedOutput output) throws Exception {
        int code = switch (failure) { case "auth" -> 401; case "unavailable" -> 503; default -> 200; };
        String body = switch (failure) {
            case "empty" -> ResponsesStubs.completed("");
            case "schema" -> ResponsesStubs.completed("{\"analysis\":\"" + PAYLOAD + "\",\"skus\":[]}");
            case "malformed" -> "{\"" + PAYLOAD;
            default -> "{\"error\":{\"message\":\"" + PAYLOAD + "\",\"type\":\"provider_error\"}}";
        };
        ResponsesStubs.stub(wireMock, code, body);
        mockMvc.perform(jsonSearch("message", PROMPT, "conversationId", UUID.randomUUID().toString()))
                .andExpect(status().is5xxServerError());
        assertPrivate(output);
    }

    private static void assertPrivate(CapturedOutput output) {
        assertThat(output.getAll()).doesNotContain(PROMPT, PAYLOAD, "Bearer test-key");
    }
}
