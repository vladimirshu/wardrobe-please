## Why

Storefront search uses one chat request to analyze the query and a second to filter the retrieved candidates when there are matches. This planned change moves orchestration to the provider, exposes catalog retrieval to MCP clients, and improves hard-constraint matching.

## Existing provider integration

The existing [migrate-to-openai-luna](../archive/2026-11-17-migrate-to-openai-luna/proposal.md) implementation supplies the GPT-6 Luna configuration used by storefront search. Separate verification of that migration is not a prerequisite for this change. This change adds the Responses integration for provider-managed MCP and verifies the MCP workflow before rollout.

## What Changes

- Expose an authenticated, read-only MCP catalog search tool that reuses the storefront retriever. Serve it with the Spring AI MCP server starter (stateless Streamable HTTP) instead of a hand-written JSON-RPC controller.
- Make the provider-managed MCP flow the only storefront search path. **BREAKING:** remove the direct two-call search, the `ecom.mcp.enabled` and `ecom.mcp.storefront` switches, the operator rollback to direct search, and the optional DeepSeek chat provider. `ecom.mcp.public-url` becomes required.
- Extract explicit catalog sizes alongside price and apply both as Qdrant filters before ranking. Batch positive and negative embedding inputs into one request where supported.
- Use one backend request to GPT-6 Luna for the entire storefront workflow. OpenAI executes the model-requested MCP search and feeds the results back to the same workflow for selection before returning.
- Align the archived filtering and model-budget requirements with the new storefront flow.

## Capabilities

### New Capabilities

- `mcp-catalog-search` provides typed, read-only candidate retrieval to authenticated clients through the Spring AI MCP server.

### Modified Capabilities

- `query-analysis-guardrail` adds catalog size extraction and defines the model verdict before retrieval and deterministic validation at the MCP boundary.
- `product-vector-retrieval` adds exact size filtering and batches embeddings.
- `rag-product-filtering` defines candidate selection within the provider-managed workflow and deterministic response validation.
- `llm-cost-budget` bounds provider requests, output tokens and retrieval calls for storefront search.
- `chat-model-provider` keeps OpenAI as the only provider and moves the request to the Responses API.

## Impact

Wardrobe backend search, Qdrant catalog payload and index, and deployment access controls. Deployments must set `ECOM_MCP_PUBLIC_URL` and expose `/api/v1/mcp` to the provider. Code, prompts and tests for the direct search path and for DeepSeek are deleted. The existing storefront route and response fields remain compatible. Search interpretation can include an optional size field.
