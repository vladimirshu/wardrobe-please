## Why

The owner wants to keep the five-minute sweeper active while the weekday start/stop schedules are disabled, so a closed-by-default demo still stops woken sessions after ~20 minutes. Today `schedules_enabled` disables the sweeper together with the weekday schedules.

## What Changes

- Add a `sweeper_enabled` boolean to the deployment configuration (default `true`) that controls only the five-minute sweeper schedule.
- `schedules_enabled` now controls only the weekday start and weekday stop schedules.
- The deploy wrapper validates both flags and passes each to the control stack on every deployment.

## Capabilities

### New Capabilities

<!-- none -->

### Modified Capabilities

- `availability-schedule`: split deployment enablement into schedule enablement and sweeper enablement.

## Impact

`infra/deploy.config.example.json`, `infra/scripts/deploy.py`, `infra/lib/control-plane-stack.ts`, related tests, the `availability-schedule` specification and the runbook. No frontend or backend service change.
