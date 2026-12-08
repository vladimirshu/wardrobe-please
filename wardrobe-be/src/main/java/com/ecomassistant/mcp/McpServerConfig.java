package com.ecomassistant.mcp;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import org.springframework.ai.mcp.server.common.autoconfigure.properties.McpServerStreamableHttpProperties;
import org.springframework.ai.mcp.server.webmvc.transport.WebMvcStatelessServerTransport;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.ServerRequest;
import tools.jackson.databind.json.JsonMapper;
import java.util.Map;

/**
 * Spring AI serves the MCP protocol (stateless Streamable HTTP, JSON responses). This only hands
 * the identity authenticated by {@link McpEndpointFilter} to the tool method.
 */
@Configuration(proxyBeanMethods = false)
class McpServerConfig {
    /** Registered here, not as a component, so web slice tests do not need MCP beans. */
    @Bean
    FilterRegistrationBean<McpEndpointFilter> mcpEndpointFilter(McpProperties properties, SearchLeases leases) {
        var registration = new FilterRegistrationBean<>(new McpEndpointFilter(properties, leases));
        registration.addUrlPatterns(McpProperties.ENDPOINT);
        return registration;
    }

    @Bean
    WebMvcStatelessServerTransport webMvcStatelessServerTransport(
            @Qualifier("mcpServerJsonMapper") JsonMapper jsonMapper, McpServerStreamableHttpProperties properties) {
        if (!McpProperties.ENDPOINT.equals(properties.getMcpEndpoint()))
            throw new IllegalStateException("spring.ai.mcp.server.streamable-http.mcp-endpoint must be " + McpProperties.ENDPOINT);
        return WebMvcStatelessServerTransport.builder()
                .jsonMapper(new JacksonMcpJsonMapper(jsonMapper))
                .messageEndpoint(properties.getMcpEndpoint())
                .contextExtractor(request -> McpTransportContext.create(Map.of(McpIdentity.CONTEXT_KEY,
                        ((ServerRequest) request).servletRequest().getAttribute(McpIdentity.ATTRIBUTE))))
                .build();
    }
}
