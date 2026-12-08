package com.ecomassistant.mcp;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;

/**
 * Transport-level checks in front of the Spring AI MCP endpoint: bearer authentication, Origin,
 * protocol version, content type and a request size cap. Only the tool itself sees the identity.
 */
class McpEndpointFilter extends OncePerRequestFilter {
    private static final int MAX_BODY = 32768;
    private static final Set<String> VERSIONS = Set.of("2025-03-26", "2025-06-18", "2025-11-25");
    private final McpProperties properties;
    private final SearchLeases leases;

    McpEndpointFilter(McpProperties properties, SearchLeases leases) {
        this.properties = properties; this.leases = leases;
    }

    @Override protected boolean shouldNotFilter(HttpServletRequest request) {
        return !McpProperties.ENDPOINT.equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader("Cache-Control", "no-store");
        McpIdentity identity = authenticate(request);
        if (identity == null) {
            response.setHeader("WWW-Authenticate", "Bearer");
            response.setStatus(401); return;
        }
        if (!validOrigin(request)) { response.setStatus(403); return; }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST"); response.setStatus(405); return;
        }
        String contentType = request.getContentType();
        if (contentType == null || !contentType.toLowerCase().startsWith("application/json")) {
            response.setStatus(415); return;
        }
        String version = request.getHeader("MCP-Protocol-Version");
        if (version != null && !VERSIONS.contains(version)) { response.setStatus(400); return; }
        byte[] body = request.getInputStream().readNBytes(MAX_BODY + 1);
        if (body.length > MAX_BODY) {
            if (identity.lease() != null) identity.lease().fail();
            response.setStatus(413); return;
        }
        request.setAttribute(McpIdentity.ATTRIBUTE, identity);
        chain.doFilter(new CachedBodyRequest(request, body), response);
    }

    private McpIdentity authenticate(HttpServletRequest request) {
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.startsWith("Bearer ") || authorization.length() > 512) return null;
        String token = authorization.substring(7);
        var lease = leases.find(token);
        if (lease != null) return new McpIdentity(null, lease);
        for (var entry : properties.clients().entrySet())
            if (MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8), entry.getValue().getBytes(StandardCharsets.UTF_8)))
                return new McpIdentity(entry.getKey(), null);
        return null;
    }

    private boolean validOrigin(HttpServletRequest request) {
        String origin = request.getHeader("Origin");
        if (origin == null) return true;
        URI url = URI.create(properties.publicUrl());
        return origin.equals(url.getScheme() + "://" + url.getRawAuthority());
    }

    private static final class CachedBodyRequest extends HttpServletRequestWrapper {
        private final byte[] body;
        CachedBodyRequest(HttpServletRequest request, byte[] body) { super(request); this.body = body; }
        @Override public ServletInputStream getInputStream() {
            var in = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override public int read() { return in.read(); }
                @Override public int read(byte[] b, int off, int len) { return in.read(b, off, len); }
                @Override public boolean isFinished() { return in.available() == 0; }
                @Override public boolean isReady() { return true; }
                @Override public void setReadListener(ReadListener listener) { throw new UnsupportedOperationException(); }
            };
        }
        @Override public java.io.BufferedReader getReader() {
            return new java.io.BufferedReader(new java.io.InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }
        @Override public int getContentLength() { return body.length; }
        @Override public long getContentLengthLong() { return body.length; }
    }
}
