# Repository instructions
- Keep technical documentation in English.
- Read [docs/architecture.md](docs/architecture.md) before changing the project.
- By default, maintain only two architecture diagrams and their brief descriptions: the system context diagram in `docs/diagrams/system-context.svg` and the AWS infrastructure diagram in `docs/diagrams/aws-infrastructure.svg`, both embedded in `docs/architecture.md`. Update them when a repository change affects the depicted system or infrastructure, keeping source links consistent with the implementation.
- Do not add or maintain other architecture documentation unless explicitly requested by the user or required by a specification.
- Use official AWS service icons in the AWS infrastructure diagram and keep the SVG self-contained.
- Make diagrams visually polished and easy to read: use clear boundaries, consistent typography and colors, generous spacing, and labeled relationships without overlaps. Distinguish people, external systems, and the system in scope. Use appropriate service or role icons where available, keep SVGs self-contained, and visually check rendered diagrams after changes.

## Use IntelliJ IDEA MCP when available

Prefer the IntelliJ IDEA / JetBrains MCP server for IDE-aware navigation, symbol and usage lookup, refactoring, inspections, and running project configurations when its tools are available. Confirm that the IDE has this repository open before using it. If the server is unavailable in the current session, state that limitation and use filesystem and CLI tools as needed.

## OpenSpec specifications

- Write specifications in plain, clear English for a senior developer. Do not assume principal engineer expertise. Use short sentences and simple grammar. Avoid unnecessary jargon and explain technical terms when needed.
- Before each requirement's normative text and scenarios, include:
  - **Problem:** What specific problem does this requirement solve?
  - **Why it matters:** Why should this problem be solved, and what benefit or outcome is expected?
  - **If left unresolved:** What could happen if the problem is ignored? State concrete consequences and distinguish possible risks from certain outcomes.
- Keep this context brief and specific to the requirement. Do not invent problems or consequences to justify a requirement; state uncertainty when evidence is missing.
- Keep requirements precise and testable. Preserve OpenSpec's required headings, normative keywords, and scenario format while using simple language.
- Describe the final agreed solution. When a decision changes, update all affected specification text so it stays consistent. Remove outdated alternatives and unnecessary comparisons with rejected approaches from requirements and scenarios.

### Review necessity after drafting

- Read [Project State](PROJECT_STATE.md) before drafting specifications and again when reviewing necessity. Do not invent missing facts.
- After preparing the complete specification, read it again and assess every proposed requirement. Add a **Necessity: N/10** score and a brief explanation alongside each requirement's problem and rationale. Use 0 for a problem that does not need to be solved and 10 for one that is essential to solve now.
- Base each score on the project's current context and nearest goal. State material gaps or uncertainty.
- Assess whether the problem needs solving now separately from the complexity of the proposed solution. Prefer the simplest solution that meets the current need.
- After this review, present the user with a summary table covering every proposed requirement across the specification. Sort by necessity score from highest to lowest. Include the requirement name or reference, score, brief project-specific reason, and recommendation: **Keep**, **Defer**, or **Exclude**. For requirements recommended for deferral or exclusion, explain why and any material consequences or dependencies.
- Make explicit which requirements could be excluded from the current scope in your judgment. These are recommendations; do not remove requirements solely because of this review without the user's agreement.
