## MODIFIED Requirements

### Requirement: Single query-analysis LLM call
**Problem:** Search used two sequential chat requests, which doubles latency and model cost for each allowed search.
**Why it matters:** One provider request covers analysis, retrieval and selection, so a search waits for one model round trip.
**If left unresolved:** Every search keeps paying for two model calls. The cost is certain, but small at 0-1 user per day.
**Necessity: 6/10.** This is the core goal of the change. The saving is real but small at the current volume.

For an admitted request that passes input validation, the backend SHALL make exactly one chat-provider request. Within that request the model SHALL check safety and apparel relevance, rewrite allowed searches, extract retrieval constraints, request the MCP search when allowed, and use its results to produce the final response. The backend SHALL NOT initiate a follow-up request or retry.

#### Scenario: Allowed search
- **WHEN** a valid apparel request is allowed
- **THEN** one provider request covers analysis, the MCP invocation, and the final product selection

#### Scenario: Rejected search
- **WHEN** the model rejects a request as unsafe, out of scope, or unclear
- **THEN** it returns a structured rejection within the same provider request and no MCP retrieval occurs

### Requirement: Search parameters mapped to retrieval
**Problem:** The model must pass its interpretation to retrieval in a form the backend can check.
**Why it matters:** Typed arguments let the backend compare the final interpretation with what retrieval actually used.
**If left unresolved:** The interpretation shown to the customer could differ from the filters actually applied. This is a possible correctness risk.
**Necessity: 6/10.** Needed for the evidence check. It reuses the existing argument types.

The model SHALL supply typed MCP arguments containing the rewritten search text, optional price and exact size constraints, negative examples and lowest-price ordering. The MCP server SHALL validate the arguments before retrieval and the backend SHALL check the final interpretation against the actual tool arguments.

#### Scenario: Price and size constraints
- **WHEN** the analysis extracts size M and price `LESS_THAN_OR_EQUAL 150`
- **THEN** the MCP retriever applies both constraints and the returned interpretation agrees with the tool arguments

#### Scenario: No filters supplied
- **WHEN** the analysis provides only a rewritten query
- **THEN** MCP retrieval applies no price or size constraint, no negatives and relevance ordering

### Requirement: Query analysis output validation
**Problem:** Model output can be blank, too long, not plain text or inconsistent.
**Why it matters:** Rejecting bad output keeps invalid text and bad filters away from customers and Qdrant.
**If left unresolved:** Bad model output could reach the storefront or the vector store. Possible, not certain.
**Necessity: 7/10.** The validator already exists. Applying it to the final result is cheap and protects the public response.

The system SHALL validate the final provider result and the actual retrieval arguments and SHALL respond with HTTP 500 and error `Illegal assistant response` when an allowed result has a blank or over-long `searchQuery`, any text field that is not plain text, more than 5 suggested prompts or more than 10 negative examples, or a non-positive price value.

#### Scenario: Blank search query
- **WHEN** the analysis returns `allowed = true` and `searchQuery = ""`
- **THEN** the response is HTTP 500 with error `Illegal assistant response`

#### Scenario: Negative price
- **WHEN** the analysis returns price constraint `LESS_THAN -5`
- **THEN** the response is HTTP 500 with error `Illegal assistant response`

#### Scenario: Invalid final provider result
- **WHEN** the final provider response fails schema validation or contains inconsistent retrieval evidence
- **THEN** the response is HTTP 500 with error `Illegal assistant response` and the backend sends no follow-up model request

## REMOVED Requirements

### Requirement: No tool calls for query analysis
**Reason**: The provider executes the catalog tool when the model permits the search.
**Migration**: Allow only the provider-managed catalog tool and validate invocation at the MCP boundary.

## ADDED Requirements

### Requirement: Bounded model-requested retrieval
**Problem:** The model decides whether to call the tool, so a hostile prompt or product text could ask for repeated or unauthorized retrieval.
**Why it matters:** One authorized retrieval per search caps embedding and Qdrant cost and keeps results tied to one search.
**If left unresolved:** Repeated tool calls could multiply embedding cost and let injected text steer results. Possible, not certain.
**Necessity: 8/10.** Cost control matters with a 5-10 euro monthly budget. The lease logic is already built.

The provider request SHALL expose only the read-only catalog search tool. The model SHALL assess whether to permit retrieval before invoking the tool. The MCP server SHALL execute at most one retrieval for a storefront request and reject unauthorized, expired, or repeated invocations before embedding or Qdrant calls. An invocation that the MCP server rejects for an invalid schema does not count as a retrieval. The backend SHALL reject a final response whose verdict conflicts with the observed tool activity. Existing input validation, admission, rejected-turn handling, and conversation isolation SHALL apply. Tool traffic and candidates SHALL be excluded from stored conversation turns.

#### Scenario: Repeated tool invocation
- **WHEN** the provider requests a second catalog retrieval for the same admitted search
- **THEN** the MCP server rejects the repeat before retrieval and the backend does not return products from an inconsistent response

### Requirement: Explicit catalog size extraction
**Problem:** Customers ask for sizes in plain language, and size was not a retrieval filter.
**Why it matters:** Exact size filtering returns products that list the requested size.
**If left unresolved:** Size requests would be ranked by similarity only, so unsuitable products could appear. Certain, but only a quality loss.
**Necessity: 4/10.** A useful feature for a demo, but the product works without it. It also adds a payload and index change.

The model SHALL extract one explicit size in the catalog convention when present, retain it across applicable conversational refinements, and ask for clarification through the existing rejection response if conversion or disambiguation is needed. The successful response SHALL include the validated size in the interpretation when present.

#### Scenario: Size persists across a refinement
- **WHEN** a customer searches for size M jackets and then narrows their budget
- **THEN** the next retrieval and returned interpretation include size M and the updated price constraint
