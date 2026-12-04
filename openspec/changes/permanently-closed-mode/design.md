## Context

The demo runs on a single EC2 instance started by weekday Scheduler rules and stopped by a five-minute sweeper outside the opening window. The opening window is defined once in `wardrobe-fe/src/config/opening-hours.json`, which the frontend build bundles and the CDK reads to create schedules. A visitor can always start the instance through `GET /api/v1/control/up`.

The owner wants a `permanently_closed` flag that parks the demo: no automatic start, instance down by default, on-demand start still possible, and the storefront never silently opens.

## Goals / Non-Goals

**Goals:**
- One checked-in flag read by both the storefront and the AWS control plane.
- When set, suspend the weekday start/stop schedules while keeping the visitor wake and the 20-minute sweeper.
- Keep the storefront gate correct: always show the gate, never auto-open in hours.

**Non-Goals:**
- No change to `wardrobe-be`, the wake endpoint contract, IAM, or AWS security.
- No hard shutdown that blocks the visitor wake (the owner chose visitor wake to remain).
- No new flag in `deploy.config.json`; the flag stays in the shared checked-in file.

## Decisions

1. **Store the flag in `opening-hours.json`** as an optional boolean `permanently_closed` defaulting to false. Both the frontend `parseSchedule` and infra `validateOpeningHours` accept it, so the frontend build and the CDK stay in sync. Alternative rejected: a separate `deploy.config.json` flag would not reach the frontend at runtime and would split one schedule into two sources of truth.

2. **Suspend only the Start and Stop schedules, keep the sweeper.** The CDK skips the weekday Start/Stop `CfnSchedule` resources when `permanently_closed` is true and still creates the five-minute sweeper. `isOpen` returns false while closed, so the sweeper treats every running instance as off-hours and stops it after 20 minutes. Alternative rejected: disabling the sweeper too would leave a woken instance running indefinitely and cost money.

3. **Frontend gating.** When closed, `useAvailabilityGate` ignores the opening-window branch and always takes the control (wake) path: it never probes health as a primary signal, and `ensureReady`/`reportFailure` always re-check through control. The panel hides the misleading "Opening hours" line but keeps the resting copy and the Start demo action.

4. **Validation fails closed.** A non-boolean `permanently_closed` fails both `parseSchedule` (build) and `validateOpeningHours` (deploy), matching the existing strictness for tz/days/times.

## Risks / Trade-offs

- [Opening-hours line disappears while closed] → The panel already says "A little rest for the demo." and "Start it any time.", so removing the hours line is coherent while closed.
- [Flag left true and forgotten] → The demo silently stops auto-starting. The owner is the only editor of the checked-in file, and toggling it back requires the ordinary rebuild/redeploy documented for schedule changes.
- [`schedules_enabled=false` plus `permanently_closed=true`] → No schedules at all, so a woken instance would not be swept off. This is an operator-controlled edge case; the sweeper remains the sole stop when closed is set alone.

## Migration Plan

No data migration. Change the JSON, then rebuild and redeploy the frontend and the control stack together, as required for any schedule change. Rollback is reverting the flag to false and redeploying.

## Open Questions

None — the owner confirmed visitor wake stays available and the flag lives in the shared checked-in config.
