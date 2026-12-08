## Context

`schedules_enabled` (in `deploy.config.json`, default true) currently controls all three EventBridge Scheduler resources: the weekday 08:00 start, the 22:00 stop, and the five-minute sweeper. The owner wants the sweeper to stay on while the weekday schedules are off, so a woken demo still shuts down after ~20 minutes.

## Goals / Non-Goals

**Goals:**
- One independent switch for the sweeper.
- Keep the sweeper on by default (today's behavior).
- Leave `stop_after_deploy` and `permanently_closed` unchanged.

**Non-Goals:**
- No frontend change: the storefront does not read the sweeper.
- No change to the sweeper Lambda logic or the 20-minute rule.

## Decisions

1. **Store `sweeper_enabled` in `deploy.config.json`** (gitignored operator config), default `true`, validated as a boolean like `schedules_enabled`. The example file supplies the default through the `defaults | config` merge, so existing configs are unaffected.

2. **Decouple in the CDK stack.** `SchedulesEnabled` gates only the weekday start/stop schedules; a new `SweeperEnabled` parameter gates only the five-minute sweeper. The sweeper schedule is always created, but its `State` is conditional on `SweeperEnabled` instead of `SchedulesEnabled`.

3. **`deploy.py` validates `sweeper_enabled` and passes `WardrobeControlPlane:SweeperEnabled`** on every deployment, mirroring `schedules_enabled`.

## Risks / Trade-offs

- [`schedules_enabled=false` now leaves the sweeper on] → This is the intended change; to disable everything set both flags to false.
- [`permanently_closed=true` plus `sweeper_enabled=false`] → A woken instance is never swept off; this is an explicit operator choice.

## Migration Plan

No data migration. Add the flag and redeploy with `bash infra/deploy.sh`; existing configs keep their behavior because `sweeper_enabled` defaults to true.
