# Wardrobe, Please backend

Spring Boot service behind the storefront search API (`POST /api/v1/search`). See the
repository root `Readme.md` for the overall project and how to run it locally.
The compiler and tests use Java 25 LTS; the Docker builder/runtime use Temurin 25.
Build with `./gradlew bootJar`; run the packaged artifact on Java 25 (see runtime limits below).
For offline verification against local Testcontainers Qdrant, use
`QDRANT_USE_TLS=false QDRANT_API_KEY= ./gradlew test --offline` so an inherited
cloud TLS setting cannot affect local fixtures.

## Provider-managed MCP search

Every storefront search is one OpenAI Responses request. The model interprets the message,
calls the backend's `search_catalog` MCP tool once, and selects SKUs from the candidates.
There is no direct (two-call) search mode and no flag to switch modes.

The MCP server is the Spring AI MCP server starter (`spring-ai-starter-mcp-server-webmvc`)
in `STATELESS` mode at `/api/v1/mcp`: Streamable HTTP with JSON responses, no sessions or
SSE streams. The tool is the `@McpTool` method in `CatalogSearchTool`.
`McpEndpointFilter` authenticates callers in front of it. There is no separate MCP service.

| Property | Default | Meaning |
|---|---|---|
| `ecom.mcp.public-url` | **required** (`ECOM_MCP_PUBLIC_URL`) | Public HTTPS URL ending in `/api/v1/mcp`; the provider calls it back. The app does not start without it |
| `ecom.mcp.max-output-tokens` | `1200` | Total Responses output cap including reasoning |
| `ecom.mcp.responses-url` | OpenAI `/v1/responses` | Provider endpoint; override only for isolated tests |
| `ecom.mcp.clients.<identity>` | none | Optional external MCP bearer secret, at least 32 characters; inject as a secret |
| `spring.ai.mcp.server.*` | see `application.yml` | Spring AI MCP server settings; keep `protocol: STATELESS` and the endpoint path |

The backend creates an opaque per-search bearer token; no static MCP secret is needed for the
storefront. OpenAI uses the token for discovery and one retrieval. The backend checks the final
analysis and selected SKUs against its own recorded tool result. Calls share the 25-second
deadline; the Responses send has no retries, redirects or follow-ups. A failed search returns an
error; there is no fallback.

For local development the provider cannot reach `localhost`: set `ECOM_MCP_PUBLIC_URL` to an HTTPS
tunnel that forwards `/api/v1/mcp` to the backend.

Catalog startup upgrades size payload/index automatically and verifies readiness.
Size is an optional interpretation field. Positive/negative queries use one embedding
batch. External MCP invocations have their own client identity and existing admission
limits; storefront callbacks do not charge the same search twice.

See [architecture](../docs/architecture.md) and
[verification/rollout](openspec/changes/latency-first-mcp-catalog-search/verification.md).

## Cost controls and operations

An admitted search makes one OpenAI Responses request (GPT-6 Luna by default) and one
`text-embedding-3-small` embedding batch inside the permitted catalog retrieval.
Truncated, refused or invalid provider output fails the search; nothing is replayed.

`product.search` uses programmatic Micrometer timing on both successful and failed
service calls, retaining the `class`, `method` and `exception` tags. It adds no
message or conversation tags. OAuth2 login and AspectJ dependencies are removed;
Spring Security, validation, Qdrant and health/readiness remain.

Configure the limits in `application.yml`:

| Property | Default | Meaning |
|---|---|---|
| `ecom.limits.per-minute` | 5 | accepted searches per client per minute |
| `ecom.limits.per-hour` | 20 | accepted searches per client per hour |
| `ecom.limits.daily-budget` | 300 | accepted searches per UTC day across all clients |
| `ecom.limits.trusted-proxy-hops` | 1 | trusted `X-Forwarded-For` entries, counted from the right |
| `spring.ai.openai.chat.max-retries` | 0 | required: disable independent SDK retries |
| `spring.ai.openai.embedding.max-retries` | 0 | required: disable independent embedding SDK retries |
| `ecom.search.max-results` | 10 | maximum number of selected products returned |
| `spring.ai.retry.max-attempts` | 0 | required: Spring AI 2.0.2 maps this property to `maxRetries`; 0 means one initial send |

A rejected search returns HTTP 429 with a `Retry-After` header and a body
`{"code":"RATE_LIMITED"|"DAILY_BUDGET_EXHAUSTED","message":"..."}` (see `openapi.yaml`).

### Search execution budget

`SearchBudgetFilter` starts a monotonic **25-second deadline** before POST search JSON
binding/validation and admission. All synchronous stages and the conversation-lock wait
share it. Each embedding attempt gets **min(5 seconds, remaining time)** including
connection, headers and the complete response body. Qdrant gets only the remaining
search deadline. One search permits **three extra downstream attempts total**, shared
by transient embedding and Qdrant retries. The single Responses request has no retries.
Initial calls to distinct stages do not consume extras; admission runs once.

Search HTTP uses cancellable calls with connection recovery and redirects disabled.
OpenAI request options carry the dynamic timeout, and HTTP bodies are buffered while
cancellation remains active.
Qdrant uses a gRPC deadline plus explicit cancellation. The deadline timer also interrupts
lock/retry waits. Backoff is 100ms, or a valid provider `Retry-After`; a delay that cannot
fit fails immediately. No new call starts after expiry. HTTP 408/429/500/502/503/504,
transport I/O failures and transient Qdrant statuses can retry; input/admission rejection
cannot. Independent SDK/Spring retry properties must remain zero (checked at startup),
and gRPC service retries are disabled. These shared client defaults also disable native
retry loops outside search; startup import and health/browsing retain their separate
timeouts and do not receive the search deadline or its retry loop.

Expiry or exhausted provider timeouts returns **504** with
`{"error":"Search timed out"}`, with no prompt/provider body in the timeout response or
log. Buffered search responses prevent an expired result being committed as success.
Already completed memory/admission work is not rolled back. Local cancellation cannot
guarantee a remote provider stops processing or charging an accepted call.

The storefront retains its **30-second** timeout, preserves failed input, checks readiness
and never replays a search automatically. A successful readiness check keeps the gate
open. See the
[verification record](../openspec/changes/archive/2026-11-23-search-timeout-budget/verification.md).

### In-memory limitation

The per-client rate-limit buckets and the daily-budget counter live in process memory
only. They reset to zero whenever the application restarts, and they are not shared
between instances. Repeated restarts can therefore raise the day's effective ceiling; the
per-client limits still apply after every restart. See the provider spending controls below.

### Required before the first public link (runbook step)

Configure spending controls for the dedicated OpenAI project used by the demo.
See [OpenAI project limits](https://help.openai.com/en/articles/9186755-managing-projects-in-the-api-platform)
and [prepaid billing](https://help.openai.com/en/articles/8264644-setting-up-and-managing-prepaid-api-billing).

Use the same `products` collection when changing chat providers. For the live checks,
see [provider migration verification](openspec/changes/archive/2026-11-17-migrate-to-openai-luna/verification.md).

Search accepts JSON only; deploy frontend and backend together. Example:

```sh
curl -X POST http://localhost:8080/api/v1/search \
  -H 'Content-Type: application/json' \
  -d '{"message":"blue cotton jacket","conversationId":"session_42","clearMemory":false}'
```

`message` and `conversationId` are required; omitted `clearMemory` defaults to false.
Search fields bind only from the body. GET returns 405; missing or malformed JSON
and invalid fields return 400, and unsupported content types return 415, before
quota admission or downstream calls.


## Runtime memory

`runtime-jvm.args` supplies **`-Xms64m -Xmx256m`** to the Docker entrypoint and
Gradle `bootRun`. GC selection and metaspace sizing use JVM defaults. Gradle and
test JVMs keep independent settings. Compose caps the backend at **640 MiB**,
with equal `mem_limit`/`memswap_limit` values to disable backend swap.

Start the stack from the repository root:

```sh
docker compose up --build
```

For a packaged run from this directory:

```sh
./gradlew bootJar
java @runtime-jvm.args -jar build/libs/wardrobe-please-0.0.1-SNAPSHOT.jar
```

Supply the existing provider/Qdrant environment settings. Plain `java -jar` and
IDE launches do not automatically load this file; add
`@/absolute/path/to/wardrobe-be/runtime-jvm.args` to IDE VM options. Avoid inherited
heap/GC overrides when comparing runs. Edit the shared file and rebuild the image
to change JVM limits; a container-limit change alone does not change the heap cap.

Use `docker stats` to inspect container memory. The 640 MiB cap covers the whole
backend container, not just its heap. Local frontend/Qdrant use additional memory.
AWS starts with a 1 GiB micro candidate (remote Qdrant), with small as fallback;
OS/Docker/SSM headroom and real-provider load still need validation. Nano experiments
and the separate memory-profile override/benchmark runner were removed.

Rollback requires the retained Java 17 artifact/image and its runtime together.
The Java 25 artifact cannot run on Java 17. No AWS deployment or instance resize
is part of the Java upgrade.
