package com.ecomassistant.mcp;

import com.ecomassistant.guardrails.QueryAnalysisValidator;
import com.ecomassistant.limits.SearchAdmission;
import com.ecomassistant.limits.SearchRejectedException;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Transport filter and tool behaviour that does not need the full MCP server. */
class McpEndpointTest {
    private static final String TOKEN = "external-client-token-01234567890123456789";
    private final CatalogRetrieval retrieval = mock(CatalogRetrieval.class);
    private final SearchAdmission admission = mock(SearchAdmission.class);
    private final McpEndpointFilter filter = new McpEndpointFilter(new McpProperties("https://catalog.test/api/v1/mcp",
            "https://api.openai.com/v1/responses", 1200, Map.of("external", TOKEN)), new SearchLeases());
    private final CatalogSearchTool tool = new CatalogSearchTool(retrieval, admission, new QueryAnalysisValidator());

    @Test void onlyAuthorizedClientsReachTheServerAndInvalidOriginsAreForbidden() throws Exception {
        var unauthorized = request("POST"); unauthorized.removeHeader("Authorization");
        assertThat(run(unauthorized).getStatus()).isEqualTo(401);
        assertThat(run(unauthorized).getHeader("WWW-Authenticate")).isEqualTo("Bearer");
        var wrong = request("POST"); wrong.removeHeader("Authorization"); wrong.addHeader("Authorization", "Bearer wrong");
        assertThat(run(wrong).getStatus()).isEqualTo(401);
        var origin = request("POST"); origin.addHeader("Origin", "https://attacker.test");
        assertThat(run(origin).getStatus()).isEqualTo(403);
        assertThat(run(request("GET")).getStatus()).isEqualTo(405);
        assertThat(run(request("DELETE")).getHeader("Allow")).isEqualTo("POST");
        var response = run(request("POST"));
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        verifyNoInteractions(admission, retrieval);
    }
    @Test void transportLimitsRejectUnsupportedContentVersionAndOversizedBodies() throws Exception {
        var text = request("POST"); text.setContentType("text/plain");
        assertThat(run(text).getStatus()).isEqualTo(415);
        var version = request("POST"); version.addHeader("MCP-Protocol-Version", "1999-01-01");
        assertThat(run(version).getStatus()).isEqualTo(400);
        var large = request("POST"); large.setContent(new byte[32769]);
        assertThat(run(large).getStatus()).isEqualTo(413);
        var other = new MockHttpServletRequest("GET", "/api/v1/products");
        assertThat(run(other).getStatus()).isEqualTo(200);
    }
    @Test void externalRetrievalIsAdmittedOnceUnderItsConfiguredIdentity() {
        doThrow(new SearchRejectedException(SearchRejectedException.CODE_RATE_LIMITED, 60)).when(admission).admit("mcp:external");
        var result = call(Map.of("searchQuery", "jacket"), "jacket", null, null, null, null);
        assertThat(result.isError()).isTrue();
        assertThat(((TextContent) result.content().get(0)).text()).isEqualTo("ADMISSION_REJECTED");
        verify(admission, times(1)).admit("mcp:external"); verifyNoInteractions(retrieval);
    }
    @Test void arbitraryFiltersAndInvalidValuesCannotReachAdmissionOrRetrieval() {
        var unknown = call(Map.of("searchQuery", "jacket", "filter", "price > 0"), "jacket", null, null, null, null);
        var blank = call(Map.of("searchQuery", " "), " ", null, null, null, null);
        for (var result : List.of(unknown, blank)) {
            assertThat(result.isError()).isTrue();
            assertThat(((TextContent) result.content().get(0)).text()).isEqualTo("INVALID_ARGUMENTS");
        }
        verifyNoInteractions(admission, retrieval);
    }

    private io.modelcontextprotocol.spec.McpSchema.CallToolResult call(Map<String, Object> arguments, String query,
            List<String> negatives, com.ecomassistant.guardrails.PriceConstraint price, String size, Boolean cheapest) {
        var context = McpTransportContext.create(Map.of(McpIdentity.CONTEXT_KEY, new McpIdentity("external", null)));
        var request = CallToolRequest.builder().name(CatalogSearchTool.NAME).arguments(arguments).build();
        return tool.searchCatalog(context, request, query, negatives, price, size, cheapest);
    }
    private MockHttpServletResponse run(MockHttpServletRequest request) throws Exception {
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }
    private static MockHttpServletRequest request(String method) {
        var request = new MockHttpServletRequest(method, "/api/v1/mcp");
        request.addHeader("Authorization", "Bearer " + TOKEN);
        request.addHeader("Accept", "application/json, text/event-stream");
        request.setContentType("application/json");
        request.setContent("{}".getBytes());
        return request;
    }
}
