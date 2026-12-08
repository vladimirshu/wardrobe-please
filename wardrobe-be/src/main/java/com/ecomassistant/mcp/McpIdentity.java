package com.ecomassistant.mcp;

/** Authenticated MCP caller: either an external client or the capability of one storefront search. */
public record McpIdentity(String client, SearchLeases.Lease lease) {
    static final String ATTRIBUTE = McpIdentity.class.getName();
    static final String CONTEXT_KEY = "identity";
    @Override public String toString() { return "McpIdentity"; }
}
