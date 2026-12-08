## MODIFIED Requirements

### Requirement: Storefront chat provider configuration
**Problem:** Storefront search runs through the OpenAI Responses API with a provider-managed MCP tool. The optional DeepSeek provider cannot run that workflow, so keeping a provider switch would only add a mode that does not work.
**Why it matters:** One provider, one model setting and no switch keep the search path small and the configuration unambiguous.
**If left unresolved:** The specification would describe a provider choice that the application no longer offers, and readers could try to enable it. This is a certain documentation conflict.
**Necessity: 7/10.** The specification must match the code after the DeepSeek removal. The cost is a text edit. It also removes a maintenance burden for a solo developer.

The backend SHALL use OpenAI for storefront search. Each storefront search request SHALL send the model configured in `spring.ai.openai.chat.model` (default `gpt-6-luna`) and `reasoning.effort: "low"` to `POST /v1/responses`. The backend SHALL obtain credentials through runtime configuration and SHALL NOT automatically fall back to another model or provider. Embeddings SHALL use OpenAI.

#### Scenario: Inspect outbound request
- **WHEN** an admitted storefront request is sent to the provider
- **THEN** one request targets the Responses API with the configured GPT-6 Luna model, low reasoning effort and the catalog MCP tool

### Requirement: Structured query analysis compatibility
**Problem:** The backend must trust the provider's structured analysis before it uses the analysis for retrieval checks and response mapping.
**Why it matters:** A strict output schema, plus rejection of incomplete or refused output, keeps partial text away from retrieval and the storefront.
**If left unresolved:** Truncated or refused output could be treated as a valid interpretation. Possible risk.
**Necessity: 7/10.** The check is small and protects the public response. The old requirement named two providers and is rewritten for one.

The Responses request SHALL preserve the existing analysis schema, verdict handling, application conversation history, validation behavior and configured output bound. It SHALL send a strict JSON schema output format and `store: false`. The backend SHALL reject incomplete responses, refusals and invalid results.

#### Scenario: Conversational refinement
- **WHEN** a customer updates their budget in a follow-up
- **THEN** the request includes the relevant conversation context and the validated interpretation reflects the updated budget

#### Scenario: Incomplete provider response
- **WHEN** the provider terminates without a valid result
- **THEN** the backend returns the search failure, does not return products and sends no follow-up request
