## ADDED Requirements

### Requirement: Authenticated catalog search tool
**Problem:** The AI provider can only run catalog retrieval if the backend publishes it as an MCP tool. The tool reads the catalog and calls paid embedding and vector services, so anonymous callers must not reach it.
**Why it matters:** One authenticated tool lets the provider run analysis, retrieval and selection in a single request.
**If left unresolved:** Without the tool, the one-request search flow cannot work. Without authentication, anyone who finds the URL could spend embedding quota. This is a possible risk, not a certain one.
**Necessity: 9/10.** The one-request flow cannot work without the tool. Authentication costs little. The remaining risk is small for a demo with 0-1 user per day, but unauthenticated embedding spend would break the 5-10 euro budget.

The backend SHALL expose one read-only `search_catalog` MCP tool through the Spring AI MCP server starter. The server SHALL run in stateless Streamable HTTP mode at `/api/v1/mcp` and answer with JSON. Tool listing and invocation SHALL require an authorized client identity. Invocations SHALL be subject to per-client admission limits and a bounded deadline. The endpoint SHALL be part of every deployment. The backend SHALL NOT start without a valid public HTTPS URL for the endpoint.

#### Scenario: Unauthorized client
- **WHEN** a client without valid authorization attempts to list or call the tool
- **THEN** access is denied with HTTP 401 before any tool method, embedding or Qdrant work

#### Scenario: Cross-origin browser request
- **WHEN** a request carries an `Origin` header that differs from the public URL origin
- **THEN** the backend rejects it with HTTP 403

#### Scenario: Stateless transport
- **WHEN** a client sends a GET or DELETE request to the endpoint
- **THEN** the backend answers HTTP 405 and does not open a session or an event stream

#### Scenario: Missing public URL
- **WHEN** the backend starts without an HTTPS public URL that ends with `/api/v1/mcp`
- **THEN** startup fails with a configuration error

### Requirement: Typed retrieval contract
**Problem:** The model chooses the tool arguments. A wrong or hostile argument could change the Qdrant filter or the result size.
**Why it matters:** Typed, bounded arguments keep the model away from raw filters and result caps. Retrieval cost stays predictable.
**If left unresolved:** A caller could read data outside the intended filters or request very large result sets. The model does not currently receive raw filter access, so this is a possible risk.
**Necessity: 7/10.** The contract is cheap, because Spring AI generates the schema from the method signature. It prevents most cost and data-scope surprises. A public demo with a prompt-driven model still justifies it.

The tool SHALL accept a normalized search query, optional typed price constraint, optional exact catalog size, bounded negative examples, and a lowest-price flag. Spring AI SHALL generate the advertised input schema from the tool method parameters. The tool SHALL reject unknown fields and SHALL validate semantic bounds before retrieval. Arguments that fail the advertised schema or type conversion SHALL be rejected by the MCP server without retrieval. The tool SHALL use the shared retrieval implementation and the server-configured result cap.

#### Scenario: Valid filtered tool call
- **WHEN** a permitted client requests a jacket under €150 in size M
- **THEN** the tool returns an ordered, bounded candidate list whose products satisfy both filters

#### Scenario: Caller attempts to control retrieval
- **WHEN** the payload supplies a collection name, raw filter, or caller-selected result limit
- **THEN** the tool returns an `INVALID_ARGUMENTS` error result before embedding or database work

### Requirement: Grounded tool response
**Problem:** The model must tell an empty catalog match from a broken dependency. If both look the same, the customer sees "no products" for an outage.
**Why it matters:** Distinct results let the backend return a correct empty list or a correct error.
**If left unresolved:** Outages would look like empty search results. The customer would not know to retry. This is a certain loss of correctness whenever Qdrant fails.
**Necessity: 6/10.** It matters for correct behavior, but a demo without users tolerates misleading empty results. The implementation cost is small.

The tool SHALL return structured catalog facts with candidate SKUs in retrieval order. It SHALL distinguish a successful empty list from validation errors, admission rejection and dependency failures by using the MCP error flag and a fixed error code. The tool SHALL exclude secrets, internal diagnostics and conversation history.

#### Scenario: Vector store timeout
- **WHEN** Qdrant exceeds the retrieval deadline
- **THEN** the tool returns an error result with code `RETRIEVAL_TIMEOUT` and the host does not interpret it as an empty catalog match

### Requirement: Storefront release criteria
**Problem:** The simulated provider in local tests cannot show how the real provider serializes MCP traffic, forwards the bearer token or chooses tools.
**Why it matters:** A live check shows that the one-request flow works with the real provider before customers rely on it.
**If left unresolved:** The flow could fail in production in ways local tests cannot show. Because MCP is the only search path, a failure would break all storefront search. This is a possible risk until a live run happens.
**Necessity: 5/10.** MCP is now the only search path, so one live run is the only evidence that search works at all. The cost is one manual run. The demo has no users, so a short outage is acceptable.

The model-driven MCP flow SHALL be the only storefront search path. The team SHALL verify the workflow through deterministic integration tests and a real-provider smoke test in an isolated deployment before the first release that contains it. Verification SHALL cover authenticated MCP execution, exactly one actual outbound OpenAI request per admitted search, bounded retrieval, trusted candidate evidence, final response validation, conversation refinements, exact price and size constraints, material exclusions, lowest-price ordering, successful empty results and dependency failures.

#### Scenario: Verified MCP workflow
- **WHEN** the integration tests and real-provider smoke test confirm the complete workflow and its validation paths
- **THEN** the release is ready, with documented catalog readiness

#### Scenario: Inconsistent tool evidence
- **WHEN** the real-provider smoke test cannot establish that selected SKUs came from the successful MCP retrieval for the same search
- **THEN** final response verification fails and the release stays pending until trusted evidence is available
