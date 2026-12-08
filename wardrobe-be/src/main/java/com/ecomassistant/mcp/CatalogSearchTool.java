package com.ecomassistant.mcp;

import com.ecomassistant.exception.IllegalAssistantResponseException;
import com.ecomassistant.guardrails.PriceConstraint;
import com.ecomassistant.guardrails.QueryAnalysisValidator;
import com.ecomassistant.limits.SearchAdmission;
import com.ecomassistant.limits.SearchRejectedException;
import com.ecomassistant.search.SearchBudget;
import com.ecomassistant.search.SearchTimeoutException;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import org.springframework.ai.document.Document;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The one MCP tool exposed by the backend: read-only, typed catalog retrieval. */
@Component
public class CatalogSearchTool {
    static final String NAME = "search_catalog";
    /** Arguments an MCP caller may send. Anything else is rejected rather than ignored. */
    private static final Set<String> ARGUMENTS = Set.of("searchQuery", "negativeExamples", "priceConstraint",
            "size", "sortByLowestPrice");
    private final CatalogRetrieval retrieval;
    private final SearchAdmission admission;
    private final QueryAnalysisValidator validator;

    public CatalogSearchTool(CatalogRetrieval retrieval, SearchAdmission admission, QueryAnalysisValidator validator) {
        this.retrieval = retrieval; this.admission = admission; this.validator = validator;
    }

    @McpTool(name = NAME, description = "Read-only apparel catalog search. Call once after allowing the clothing request.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false))
    public CallToolResult searchCatalog(McpTransportContext context, CallToolRequest request,
            @McpToolParam(description = "Concise English apparel search query without price, size or exclusions (max 500 characters)")
            String searchQuery,
            @McpToolParam(required = false, description = "Up to 10 things to exclude, each at most 300 characters")
            List<String> negativeExamples,
            @McpToolParam(required = false, description = "One price constraint, or omit it")
            PriceConstraint priceConstraint,
            @McpToolParam(required = false, description = "One exact catalog size token such as M or 42, or omit it")
            String size,
            @McpToolParam(required = false, description = "True for cheapest-first ordering")
            Boolean sortByLowestPrice) {
        McpIdentity identity = (McpIdentity) context.get(McpIdentity.CONTEXT_KEY);
        if (identity == null) return error("UNAUTHORIZED");
        CatalogSearch search;
        try {
            if (!ARGUMENTS.containsAll(request.arguments().keySet())) throw new IllegalArgumentException();
            search = new CatalogSearch(searchQuery, negativeExamples, priceConstraint, size,
                    Boolean.TRUE.equals(sortByLowestPrice));
            validator.validate(search.analysis());
        } catch (RuntimeException ex) {
            fail(identity); return error("INVALID_ARGUMENTS");
        }
        try {
            if (identity.lease() != null) identity.lease().claim();
            else admission.admit("mcp:" + identity.client());
            Duration remaining = identity.lease() == null ? SearchBudget.TOTAL
                    : Duration.ofNanos(identity.lease().budget().remainingNanos());
            try (var budget = SearchBudget.bounded(remaining);
                 AutoCloseable cancellation = identity.lease() == null ? () -> {}
                         : identity.lease().budget().onCancel(budget::cancel)) {
                var documents = retrieval.search(search);
                budget.check();
                if (identity.lease() != null) identity.lease().complete(search, documents);
                var result = Map.of("candidates", documents.stream().map(CatalogSearchTool::facts).toList());
                return CallToolResult.builder().structuredContent(result)
                        .addTextContent(McpJson.MAPPER.writeValueAsString(result)).isError(false).build();
            }
        } catch (SearchTimeoutException ex) {
            fail(identity); return error("RETRIEVAL_TIMEOUT");
        } catch (SearchRejectedException ex) {
            fail(identity); return error("ADMISSION_REJECTED");
        } catch (IllegalAssistantResponseException ex) {
            fail(identity); return error("RETRIEVAL_NOT_PERMITTED");
        } catch (Exception ex) {
            fail(identity); return error("CATALOG_UNAVAILABLE");
        }
    }

    static Map<String, Object> facts(Document document) {
        var result = new LinkedHashMap<String, Object>();
        for (String key : List.of("sku", "title", "category", "colors", "sizes", "price", "description")) {
            Object value = document.getMetadata().get(key);
            if (value instanceof String text) value = text.substring(0, Math.min(text.length(), key.equals("description") ? 2000 : 300));
            if (value != null) result.put(key, value);
        }
        return result;
    }
    private static void fail(McpIdentity identity) { if (identity.lease() != null) identity.lease().fail(); }
    private static CallToolResult error(String code) {
        return CallToolResult.builder().isError(true).addTextContent(code).build();
    }
}
