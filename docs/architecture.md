# Architecture

Wardrobe, Please is a small AI clothing-search demo. A shopper describes clothing in natural language, and the system interprets the request, retrieves matching catalog products from Qdrant, and returns them with the validated interpretation.

This page holds the two architecture diagrams and their short descriptions. Design decisions and deeper detail live in the OpenSpec changes linked from each section.

## System context

![System context diagram](diagrams/system-context.svg)

The system in scope is **Wardrobe, Please**: a React storefront (`wardrobe-fe`) and a Spring Boot search API (`wardrobe-be`, Java 25). A **shopper** describes what they need — for example, "something warm for a rainy walk, under €100" — and browses the catalog.

Three external systems are involved:

- **Chat provider** — interprets each request and refines the retrieved candidates. OpenAI GPT-6 Luna is the default; DeepSeek Flash is an opt-in alternative.
- **OpenAI Embeddings** — embeds the interpreted query (and any negative examples) for vector search.
- **Qdrant** — the vector database. It runs locally via Docker Compose by default, or in Qdrant Cloud.

The catalog is embedded and indexed at startup. For each search, the API embeds the interpreted query, retrieves candidates from Qdrant using semantic similarity and price constraints, then asks the chat provider to select the final products.

Sources: [search flow](../wardrobe-be/openspec/changes/latency-first-mcp-catalog-search/design.md) (includes the opt-in MCP flow), [Java 25 runtime](../openspec/changes/upgrade-backend-java-25/design.md), [local setup](../Readme.md).

## AWS infrastructure

![AWS infrastructure diagram](diagrams/aws-infrastructure.svg)

The production shape is implemented in `infra/` as CDK TypeScript for `eu-central-1`, but **it has not been deployed**; local Docker Compose remains the runnable stack. Live acceptance and cost verification are still pending.

- **Edge** — a pay-as-you-go CloudFront distribution (no WAF) serves the SPA from a private S3 bucket over OAC and routes `/api/v1/*` to the backend through a CloudFront VPC Origin (private ENI) to EC2 on port 8080. A separate GET/HEAD control route reaches the control Lambda's IAM Function URL over OAC.
- **Host** — an ARM64 EC2 instance (`t4g.micro`, small as fallback) runs the non-root Spring Boot container. It has no public ingress, requires IMDSv2, disables SSH (administration uses Session Manager), and keeps an Elastic IP + Internet Gateway for outbound calls only. It pulls images from a private ECR and reads the provider keys from SSM Parameter Store (SecureString).
- **Control plane** — two Lambdas (control start/describe, sweeper off-hours stop) plus EventBridge Scheduler (weekday 08:00 start and 22:00 stop, and a 5-minute sweep). The checked-in `permanently_closed` flag (default false) suspends the weekday start/stop schedules while keeping the visitor wake and the 5-minute sweep.
- **External** — the host makes outbound calls to OpenAI and Qdrant Cloud.

Sources: [backend host](../openspec/changes/archive/2026-11-24-aws-backend-host/design.md), [control plane](../openspec/changes/archive/2026-11-24-aws-control-plane/design.md), [edge hosting](../openspec/changes/archive/2026-11-24-aws-edge-hosting/design.md), [runbook](../infra/RUNBOOK.md).
