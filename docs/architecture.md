# Architecture

Wardrobe, Please is a small AI clothing-search demo. A shopper describes clothing in natural language, and the system interprets the request, retrieves matching catalog products from Qdrant, and returns them with the validated interpretation.

This page holds the two architecture diagrams and their short descriptions. Design decisions and deeper detail live in the OpenSpec changes linked from each section.

## System context

![System context diagram](diagrams/system-context.svg)

The system in scope is **Wardrobe, Please**: a React storefront (`wardrobe-fe`) and a Spring Boot search API (`wardrobe-be`, Java 25). A **shopper** describes what they need — for example, "something warm for a rainy walk, under €100" — and browses the catalog.

Three external systems are involved:

- **Chat provider** — OpenAI GPT-6 Luna through the Responses API. One request per search interprets the message, calls back the backend's MCP `search_catalog` tool and selects the final products.
- **OpenAI Embeddings** — embeds the interpreted query (and any negative examples) for vector search.
- **Qdrant** — the vector database. It runs locally via Docker Compose by default, or in Qdrant Cloud.

The catalog is embedded and indexed at startup. For each search, the API sends one Responses request. The provider calls the API's authenticated MCP endpoint (`/api/v1/mcp`, served by the Spring AI MCP server). The API embeds the interpreted query, retrieves candidates from Qdrant using semantic similarity plus price and size constraints, and returns them to the provider. The provider selects the final products, and the API validates the selection against its own record of the retrieval.

Sources: [search flow](../wardrobe-be/openspec/changes/latency-first-mcp-catalog-search/design.md) (provider-managed MCP flow), [Java 25 runtime](../openspec/changes/upgrade-backend-java-25/design.md), [local setup](../Readme.md).

## AWS infrastructure

![AWS infrastructure diagram](diagrams/aws-infrastructure.svg)

The production stack is deployed from `infra/` as CDK TypeScript in `eu-central-1`. On 2026-12-17, live checks confirmed visitor-triggered startup from stopped EC2 to readiness, backend delivery to CloudWatch with 14-day retention, and absence of weekday cron jobs. EC2 was stopped after verification. Broader acceptance and actual cost verification remain separate.

- **Edge** — a pay-as-you-go CloudFront distribution (no WAF) serves the SPA from a private S3 bucket over OAC and routes `/api/v1/*` to the backend through a CloudFront VPC Origin (private ENI) to EC2 on port 8080. A separate GET/HEAD control route reaches the control Lambda's IAM Function URL over OAC.
- **Host** — an ARM64 EC2 instance (`t4g.micro`, small as fallback) runs the non-root Spring Boot container. It has no public ingress, requires IMDSv2, disables SSH (administration uses Session Manager), and keeps an Elastic IP + Internet Gateway for outbound calls only. It pulls images from a private ECR and reads the provider keys from SSM Parameter Store (SecureString).
- **Logs** — Docker's `awslogs` driver sends backend stdout/stderr to CloudWatch Logs in `/wardrobe/prod/backend`, with 14-day retention. It uses the host's IAM role and outbound HTTPS, with a 4 MB non-blocking buffer. The log group survives stack deletion; buffered messages can be lost before delivery.
- **Control plane** — the default is visitor-triggered operation: EC2 stays stopped until a storefront visit calls the control Lambda. The checked-in `permanently_closed: true` omits weekday cron jobs, and deployment defaults to `schedules_enabled: false`. A separate five-minute sweeper stops visitor-started instances after 20–25 minutes, even during the saved opening window. Scheduled operation remains available by setting `permanently_closed: false` and `schedules_enabled: true`, then deploying the frontend and control stack together.
- **External** — the host makes outbound calls to OpenAI and Qdrant Cloud. OpenAI also calls back `/api/v1/mcp` through the same CloudFront route, so `ECOM_MCP_PUBLIC_URL` must be the distribution's HTTPS URL.

Sources: [backend host](../openspec/changes/archive/2026-11-24-aws-backend-host/design.md), [backend log group and permissions](../infra/lib/backend-host-stack.ts), [container logging](../infra/scripts/backend.service), [control plane](../openspec/changes/archive/2026-11-24-aws-control-plane/design.md), [edge hosting](../openspec/changes/archive/2026-11-24-aws-edge-hosting/design.md), [runbook](../infra/RUNBOOK.md).
