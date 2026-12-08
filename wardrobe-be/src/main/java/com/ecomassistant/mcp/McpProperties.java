package com.ecomassistant.mcp;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import java.net.URI;
import java.util.HashSet;
import java.util.Map;

/**
 * Storefront search always runs through the provider-managed MCP workflow, so the public URL
 * that the provider calls back is mandatory.
 */
@ConfigurationProperties("ecom.mcp")
public record McpProperties(String publicUrl,
        @DefaultValue("https://api.openai.com/v1/responses") String responsesUrl,
        @DefaultValue("1200") int maxOutputTokens,
        Map<String, String> clients) {
    /** Must equal {@code spring.ai.mcp.server.streamable-http.mcp-endpoint}. */
    public static final String ENDPOINT = "/api/v1/mcp";

    public McpProperties {
        clients = clients == null ? Map.of() : Map.copyOf(clients);
        if (publicUrl == null || publicUrl.isBlank())
            throw new IllegalArgumentException("ecom.mcp.public-url is required");
        URI uri = URI.create(publicUrl);
        if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                || !ENDPOINT.equals(uri.getPath()) || uri.getQuery() != null || uri.getFragment() != null)
            throw new IllegalArgumentException("MCP public URL must be HTTPS with path " + ENDPOINT);
        if (clients.values().stream().anyMatch(token -> token.length() < 32)
                || new HashSet<>(clients.values()).size() != clients.size())
            throw new IllegalArgumentException("MCP client tokens must be unique and at least 32 characters");
        if (maxOutputTokens < 1 || maxOutputTokens > 4096)
            throw new IllegalArgumentException("Invalid MCP output token cap");
    }
    @Override public String toString() { return "McpProperties[publicUrl=" + publicUrl + "]"; }
}
