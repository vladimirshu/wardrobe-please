## Context

Before this change, `QueryAnalyzer` combines safety, apparel relevance, conversational rewrite, price extraction and negative examples in one chat completion. Qdrant applies the price constraint during retrieval. When there are candidates, the backend sends a second chat request to select SKUs and returns the matching catalog records in retrieval order. The retriever currently embeds the positive query and negative examples in separate calls. Catalog sizes currently sit in a comma-separated payload string.

The existing [migrate-to-openai-luna](../archive/2026-11-17-migrate-to-openai-luna/proposal.md) implementation supplies the provider configuration; separate migration verification is not a prerequisite. This change adds a Responses integration with one provider-managed MCP tool for the MCP search flow. OpenAI can execute the tool and resume generation inside that request. [OpenAI remote MCP](https://developers.openai.com/api/docs/guides/tools-connectors-mcp)

## Goals

Implement storefront search through one outbound chat-model request per admitted search, with provider-managed MCP retrieval and candidate selection, validated hard constraints, and reusable catalog retrieval.

## Decisions

### Keep one retrieval implementation and one provider request

Reuse one typed retrieval service and expose it through the read-only `search_catalog` MCP tool. Use authenticated Streamable HTTP, served by the Spring AI MCP server starter, with provider connectivity verified before rollout. Configure the OpenAI request to allow automatic execution only for this tool. The model owns the safety and apparel-domain decision, rewrite, structured constraint extraction, tool invocation, and candidate selection. The backend owns admission and the final deterministic checks.

```text
Customer → Backend input and admission checks
                  ↓ one POST /v1/responses
           GPT-6 Luna safety, relevance, rewrite and constraints
                  ↓ on allow
           OpenAI → search_catalog MCP → embeddings + filtered Qdrant
                  ↓ candidates returned to the provider
           GPT-6 Luna selects SKUs → final structured response
                  ↓
           Backend validates evidence and maps products → Customer
```

A rejected request terminates inside the same provider request with a refusal or clarification and no search. The application makes zero follow-up model requests, including on malformed output or timeout.

### Apply exact constraints before ranking

Keep the existing strict/inclusive price operators and lowest-price ordering. Add an optional exact size token. Use normalized keyword-array payload values derived from the catalog while retaining the CSV field used by existing product mapping. Match array elements exactly and combine size and price with AND in both the ordinary query and the lowest-price prefetch. Accept case-insensitive alphabetic sizes and numeric sizes expressed in the catalog convention. Reject ambiguous sizes that require an unverified conversion using the existing clarification response. A size match means the size is listed for the product. Keep negative examples as ranking signals and verify that selected products satisfy material exclusions using catalog facts. Batch the positive query and all negatives using the same embedding model and bind vectors by their input positions. [Qdrant payload filters](https://qdrant.tech/documentation/search/filtering/)

### Validate at the MCP and backend boundaries

The prompt instructs the model to reject unsafe, off-topic or ambiguous requests before issuing a tool call. That semantic judgment is model-owned. Independently authenticate the MCP caller and validate typed arguments, admission limits and deadlines before embedding or database work. Bind storefront tool credentials to the current search and enforce one retrieval at the MCP boundary, even if the provider requests it again. Tool discovery does not consume the retrieval allowance. Give the model only the bounded catalog facts required for selection and treat product descriptions as untrusted data.

Return either a structured refusal or a successful interpretation with selected SKUs. Verify with the live provider that its MCP result trace exposes the actual arguments and retrieved candidates. Use that evidence, or a server-owned result record bound to the same search, to verify success, interpretation, SKU membership and uniqueness, exact price and size, and catalog facts before responding. Reject inconsistent traces and dependency errors. Keep the retrieval order, including explicit price ordering. A successful tool call with zero candidates produces a successful empty result. Store the existing validated conversation summary and exclude tool traffic and candidate content from chat history.

## Migration Plan

1. Build on the existing GPT-6 Luna configuration without requiring separate migration verification. Verify the Responses API and authenticated MCP tool workflow with an opt-in smoke test before rollout; this live check does not block local implementation.
2. Add the normalized size payload and index. Change the catalog revision calculation to include the payload schema version, verify the new fields across the active catalog, and enable size filtering after readiness passes. Requests that require size filtering fail explicitly while the new payload is unavailable. Legacy records remain readable by existing product mapping.
3. Enable provider connectivity to MCP with scoped authentication and verify the one-request flow and candidate evidence. Verify the complete search workflow in an isolated deployment, including rejection before retrieval, conversation refinements, exact constraints, candidate selection and dependency failures. Release after these functional checks pass. MCP is the only search path, so there is no runtime switch. To roll back, redeploy the previous build. A failed MCP request surfaces an error during normal operation.

## Implementation decisions

### Spring AI MCP server instead of a custom controller

`spring-ai-starter-mcp-server-webmvc` (Spring AI 2.0.2, MCP Java SDK 2.1) serves the protocol
in `STATELESS` mode at `/api/v1/mcp`: JSON-RPC, `initialize`, `tools/list`, `tools/call`,
`ping`, protocol-version negotiation and JSON responses. The tool is one `@McpTool` method in
`CatalogSearchTool`; Spring AI generates its input schema from the method parameters. Stateless
mode matches the earlier design (no sessions, no SSE, no conversation locks).

Three things stay in our code because the starter has no hook for them:

- `McpEndpointFilter` runs before the starter. It checks the bearer token (per-search lease or
  configured client), Origin, `Content-Type`, `MCP-Protocol-Version` and a 32 KiB body cap, and
  answers 401/403/405/413/415. It stores the identity in a request attribute.
- `McpServerConfig` defines the stateless transport bean with a context extractor that copies that
  identity into the MCP transport context. The tool method reads it from there.
- `CatalogSearchTool` rejects unknown arguments, because the generated schema allows additional
  properties. It then runs the existing semantic validation, admission, lease and deadline logic.

Behavior that differs from the earlier hand-written endpoint, and is accepted:

- A request without the required `Accept` types gets HTTP 400 instead of 406.
- Arguments that fail the advertised schema or type conversion are rejected by the SDK as an
  error tool result before our method runs. They no longer mark the search lease as failed.
  The one-retrieval limit is unchanged, because only the first call that passes the schema can
  claim the lease. A model that corrects a malformed call can therefore still complete one search.
- Our own validation failures return an error tool result (`INVALID_ARGUMENTS`) instead of a
  JSON-RPC `-32602` error.
- The advertised schema is generated, so optional fields are not all `required`.

There is no `ecom.mcp.enabled` or `ecom.mcp.storefront` flag. The endpoint and the Responses
workflow are always on. `ecom.mcp.public-url` is required and the application fails at startup
without a valid HTTPS URL ending in `/api/v1/mcp`. The direct two-call path, its advisors and the
DeepSeek provider are removed, so the Responses workflow always uses the OpenAI configuration.
A failed MCP search never falls back automatically.

Each admitted storefront search generates an opaque 256-bit bearer capability held
only in memory. This requires one backend process; multiple replicas would need shared
capability/evidence state or routing to the originating process. It expires at the search deadline and is removed on completion.
Discovery does not consume its allowance. Repeated invocations and invocations that
fail the tool's own validation invalidate final selection. An independent callback thread uses the remaining search deadline,
linked cancellation and no conversation lock. The backend records actual validated
arguments and retrieved documents in the capability, then compares final analysis
and selection to this record. Response traces, when present, must agree. This avoids
depending on provider-specific serialization of MCP result facts.

Optional external clients use separately configured `ecom.mcp.clients.<identity>`
bearer secrets with the existing per-client and daily admission limits. Storefront
callbacks reuse the already-admitted search and do not charge admission twice.
Unknown/expired credentials cannot list tools or invoke retrieval.

One Responses HTTP call uses the remaining 25-second search deadline with a 1200-token
default cap, no redirects, retries, schema correction or follow-up sends. Embeddings
and Qdrant retain bounded dependency retries within the callback deadline. The
five-second per-attempt cap applies to embeddings but not to the single Responses
workflow, which includes the callback. Provider bodies and tool facts are not logged; memory
stores only user turns and validated analysis summaries.

Exact size tokens and a keyword index are verified before catalog readiness. The
payload schema version changes the import revision, and missing size metadata on
current-revision records triggers repair. Price and exact size filters precede both
ordinary similarity ranking and cheapest-first prefetch. Positive/negative embeddings
are submitted together and bound by response index; malformed batches fail retrieval.

Material selection is model-owned with an additional conservative deterministic check:
for recognized excluded materials, selected records must contain catalog material facts
and must not mention the excluded material, including negated mentions. This can omit
otherwise eligible products, such as descriptions saying “rather than animal down.”
It does not infer composition that the catalog does not state.

Implementation and local verification do not establish live provider compatibility.
See [verification and rollout](verification.md) for the remaining release gate.
