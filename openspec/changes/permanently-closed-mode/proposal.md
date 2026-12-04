## Why

The owner wants a way to park the demo so the EC2 instance stays stopped by default and only starts when a visitor explicitly asks, keeping cost near zero between uses without losing the on-demand demo.

## What Changes

- Add an optional `permanently_closed` boolean to the shared `opening-hours.json` (default `false`).
- When true, the CDK control plane creates no recurring weekday start or stop schedule; the instance stays stopped by default.
- The visitor-triggered wake (`GET /api/v1/control/up`) is unchanged, so an explicit "Start demo" still starts the instance.
- The storefront always shows the availability gate when closed and never opens silently inside the normal opening window.
- The five-minute sweeper still stops a woken instance after the off-hours session (about 20 minutes).

## Capabilities

### New Capabilities

<!-- none -->

### Modified Capabilities

- `availability-schedule`: add a permanently-closed mode that suspends the weekday opening window while keeping visitor wake and the off-hours sweeper.

## Impact

`wardrobe-fe/src/config/opening-hours.json`, the frontend gate (`src/gate/`), `infra/lib/opening-hours.ts`, `infra/lib/control-plane-stack.ts`, related tests, and the `availability-schedule` specification and architecture documentation. No `wardrobe-be` change and no AWS API, IAM or security change.
