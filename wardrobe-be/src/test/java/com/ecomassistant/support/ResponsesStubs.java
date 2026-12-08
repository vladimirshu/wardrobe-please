package com.ecomassistant.support;

import com.github.tomakehurst.wiremock.WireMockServer;
import tools.jackson.databind.json.JsonMapper;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static com.github.tomakehurst.wiremock.client.WireMock.*;

/** WireMock stubs for the OpenAI Responses endpoint used by storefront search. */
public final class ResponsesStubs {
    public static final String PATH = "/v1/responses";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private ResponsesStubs() {}

    /** Provider answers with a model refusal: an admitted search that never calls the MCP tool. */
    public static void stubRefusal(WireMockServer server) {
        stub(server, 200, completed(refusalText()));
    }

    public static void stub(WireMockServer server, int status, String body) {
        server.stubFor(post(urlEqualTo(PATH)).willReturn(aResponse().withStatus(status)
                .withHeader("Content-Type", "application/json").withBody(body)));
    }

    public static String completed(String outputText) {
        return write(Map.of("status", "completed", "output", List.of(Map.of("type", "message", "role", "assistant",
                "status", "completed", "content", List.of(Map.of("type", "output_text", "text", outputText))))));
    }

    public static String refusalText() {
        var analysis = new HashMap<String, Object>();
        analysis.put("allowed", false);
        analysis.put("rejectionReasons", List.of("Unrelated"));
        analysis.put("suggestedPrompts", List.of("Try a blue jacket"));
        analysis.put("searchQuery", "");
        analysis.put("negativeExamples", List.of());
        analysis.put("priceConstraint", null);
        analysis.put("sortByLowestPrice", false);
        analysis.put("size", null);
        return write(Map.of("analysis", analysis, "skus", List.of()));
    }

    private static String write(Object value) {
        return JSON.writeValueAsString(value);
    }
}
