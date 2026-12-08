package com.ecomassistant.service;

import com.ecomassistant.mcp.McpStorefrontSearch;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Service;

/**
 * Storefront search entry point. One provider request interprets the message, calls the catalog
 * MCP tool and selects SKUs; {@link McpStorefrontSearch} validates the outcome.
 */
@Service
public class ProductSearchService {
    private final McpStorefrontSearch mcpSearch;
    private final MeterRegistry meterRegistry;

    public ProductSearchService(McpStorefrontSearch mcpSearch, MeterRegistry meterRegistry) {
        this.mcpSearch = mcpSearch;
        this.meterRegistry = meterRegistry;
    }

    public SearchResult searchProducts(String message, String conversationId) {
        Timer.Sample sample = Timer.start(meterRegistry);
        String exception = "none";
        try {
            return mcpSearch.search(message, conversationId);
        } catch (RuntimeException | Error failure) {
            exception = failure.getClass().getSimpleName();
            throw failure;
        } finally {
            sample.stop(Timer.builder("product.search")
                    .description("Product search latency")
                    .tags("class", ProductSearchService.class.getName(), "method", "searchProducts",
                            "exception", exception)
                    .register(meterRegistry));
        }
    }
}
