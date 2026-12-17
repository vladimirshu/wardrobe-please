# availability-schedule Specification

## Purpose
Define visitor-triggered operation by default, optional weekday scheduling, and bounded sessions with automatic shutdown.

## Verification status
Updated and deployed on 2026-12-17. Local checks cover disabled/enabled weekday
schedules and the 19/20-minute shutdown boundary. Live checks confirmed automatic
visitor wake from stopped EC2 to UP, zero weekday cron jobs, the enabled five-minute
shutdown check, and EC2 stopped after testing. The full 20–25 minute shutdown
interval and actual monthly costs were not observed live. Historical acceptance
items remain in the [verification record](../../changes/archive/2026-11-24-aws-control-plane/verification.md).

## Requirements
### Requirement: Weekday opening window
**Problem:** A weekday start could run EC2 without visitors in the current low-usage demo.
**Why it matters:** The owner wants scheduled operation available only when explicitly enabled.
**If left unresolved:** A recurring start could create unnecessary EC2 runtime costs.
**Necessity: 9/10.** Keep the existing optional schedule, but prevent it from running in the current visitor-triggered mode.

When `schedules_enabled` is true and `permanently_closed` is false, the system SHALL start the backend instance on the configured opening days at the configured opening time and stop it on those same days at the configured closing time. The shared configuration SHALL provide the IANA time zone so both schedules follow daylight-saving changes. The saved optional schedule is Monday to Friday, 08:00–22:00 Europe/Berlin. Neither recurring start nor recurring stop SHALL run on Saturday or Sunday. The checked-in configuration SHALL set `permanently_closed` to true. In that mode, weekday cron resources, their unused condition and their scheduler role SHALL be omitted. The backend SHALL stay stopped by default while visitor-triggered wake remains available.

#### Scenario: Weekday morning
- **WHEN** scheduled operation is explicitly enabled and it is 08:00 on a Wednesday in the configured zone
- **THEN** the instance is started if it is not already running

#### Scenario: Weekday evening
- **WHEN** scheduled operation is explicitly enabled and it is 22:00 on a configured opening day in the configured zone
- **THEN** the instance is stopped if it is running

#### Scenario: Weekend
- **WHEN** it is Saturday or Sunday and nobody has woken the instance
- **THEN** the instance stays stopped

#### Scenario: Missing time zone
- **WHEN** the stack is deployed with a missing or invalid IANA time zone in the application configuration
- **THEN** the deployment fails with a clear message

#### Scenario: Permanently closed weekday
- **WHEN** the configuration marks the service permanently closed and it is 08:00 on a Wednesday in the configured zone
- **THEN** no schedule starts the instance, and it stays stopped until a visitor loads the storefront

### Requirement: Twenty-minute off-hours session
**Problem:** A visitor-started instance could stay on all day if disabled schedules still grant an opening-hours exemption.
**Why it matters:** With 0–1 users per day and a €5–10 monthly budget, each wake needs a bounded runtime.
**If left unresolved:** A visit during the saved weekday window could leave EC2 running for hours.
**Necessity: 10/10.** Shutdown is essential to the current cost goal.

With the sweeper enabled, the system SHALL stop a running instance once it has been running for at least 20 minutes, checking at least every 5 minutes. It SHALL exempt the instance only when `SchedulesEnabled` is true, `permanently_closed` is false, and the time is inside the shared opening window. Missing `SCHEDULES_ENABLED` in the sweeper environment SHALL behave as false. The window SHALL use the same configuration as the schedules. Visitor calls SHALL NOT extend the session.

#### Scenario: Wake at night
- **WHEN** a visitor wakes the instance at 23:00 and nobody else acts
- **THEN** the instance is stopped between 20 and 25 minutes after it started

#### Scenario: Wake during opening hours
- **WHEN** scheduled operation is enabled and the instance is running inside the opening window for any length of time
- **THEN** the sweeper does not stop it

#### Scenario: Wake shortly before closing
- **WHEN** scheduled operation is enabled and the instance is woken at 21:50 on a weekday
- **THEN** it is stopped by the 22:00 schedule

#### Scenario: Wake again after a session
- **WHEN** a visitor wakes the instance again after the 20-minute session ended
- **THEN** a new 20-minute session starts from the new launch time

#### Scenario: Weekend wake across 22:00
- **WHEN** a visitor wakes the instance at 21:50 on Saturday or Sunday
- **THEN** no scheduled 22:00 stop occurs and the off-hours sweeper stops it 20–25 minutes after its session started

#### Scenario: Weekday wake with schedules disabled
- **WHEN** `SchedulesEnabled` is false and a visitor wakes EC2 during the saved weekday window
- **THEN** the sweeper stops it 20–25 minutes after startup, even if `permanently_closed` is false

### Requirement: No heartbeat dependency
Starting and stopping SHALL NOT depend on any signal from visitors other than calls to the wake endpoint.

#### Scenario: Active visitor at the end of a session
- **WHEN** a visitor is searching when the 20-minute session expires
- **THEN** the instance is stopped regardless

### Requirement: Shared frontend schedule
The frontend build, schedules and sweeper SHALL derive the opening days, times and IANA time zone from the same checked-in application configuration. The opening interval SHALL include its start and exclude its end in that zone. Schedule changes SHALL include rebuilding and deploying the frontend with the updated configuration.

#### Scenario: Matching configuration
- **WHEN** the stack and frontend are built for a deployment
- **THEN** their opening days, times and IANA time zone match, including daylight-saving rules

#### Scenario: Schedule change
- **WHEN** the opening window or time zone changes
- **THEN** the corresponding frontend build receives the updated configuration and is deployed with the schedule change

### Requirement: Deployment-configured schedule enablement
**Problem:** Deployment defaults opt into scheduled runtime despite the owner's visitor-triggered operation goal.
**Why it matters:** A fresh or repeated deployment must not silently enable weekday starts.
**If left unresolved:** An omitted flag could enable unwanted recurring runtime.
**Necessity: 10/10.** Safe defaults are needed before this deployment.

The full deployment SHALL read `schedules_enabled` from its JSON configuration,
default to false when omitted, reject non-boolean values, and explicitly apply it
to the control stack's `SchedulesEnabled` parameter on every deployment. The setting
SHALL control the weekday start and stop schedules and the sweeper's opening-hours exemption. It SHALL NOT disable the sweeper itself and SHALL be independent of `stop_after_deploy`. Fresh direct CDK deployments SHALL also default to disabled weekday schedules. The example deployment configuration SHALL set `stop_after_deploy` to true and `sweeper_enabled` to true.

#### Scenario: Default disablement
- **WHEN** deployment config omits `schedules_enabled`
- **THEN** deployment explicitly disables weekday start and weekday stop

#### Scenario: Deliberate enablement
- **WHEN** the owner sets `permanently_closed` to false and `schedules_enabled` to true, then deploys the frontend and control stack together
- **THEN** the saved weekday schedule is enabled and the sweeper respects its opening window

#### Scenario: Deliberate disablement
- **WHEN** deployment config sets `schedules_enabled` to false
- **THEN** deployment explicitly disables weekday start and weekday stop, including on an existing stack

#### Scenario: Invalid value
- **WHEN** deployment config contains a string instead of a boolean for `schedules_enabled`
- **THEN** deployment fails before any AWS operation

### Requirement: Deployment-configured sweeper enablement
The full deployment SHALL read `sweeper_enabled` from its JSON configuration,
default to true when omitted, reject non-boolean values, and explicitly apply it
to the control stack's `SweeperEnabled` parameter on every deployment. The setting
SHALL control the five-minute sweeper schedule independently of `schedules_enabled`
and SHALL be independent of `stop_after_deploy`. Fresh direct CDK deployments SHALL
also default to an enabled sweeper.

#### Scenario: Default enablement
- **WHEN** deployment config omits `sweeper_enabled`
- **THEN** deployment explicitly enables the five-minute sweeper

#### Scenario: Sweeper on while schedules off
- **WHEN** deployment config sets `schedules_enabled` to false and `sweeper_enabled` to true
- **THEN** weekday start and stop are disabled while the five-minute sweeper remains enabled

#### Scenario: Deliberate disablement
- **WHEN** deployment config sets `sweeper_enabled` to false
- **THEN** deployment explicitly disables the five-minute sweeper, including on an existing stack

#### Scenario: Invalid value
- **WHEN** deployment config contains a string instead of a boolean for `sweeper_enabled`
- **THEN** deployment fails before any AWS operation

### Requirement: Permanently closed mode
**Problem:** The backend should run only when someone visits, while the saved schedule remains available for later use.
**Why it matters:** The owner is not actively job-seeking and expects little or no traffic.
**If left unresolved:** The UI and infrastructure could apply different availability rules or require an unnecessary manual start.
**Necessity: 9/10.** Keep visitor wake working with the current stopped-by-default setting.

The shared checked-in configuration SHALL support an optional boolean `permanently_closed` that defaults to false when omitted, and the current checked-in value SHALL be true. When true, the storefront SHALL automatically call the wake endpoint on a page visit at any time, without requiring a start-button click. It SHALL open only after control confirms UP. With no visitor request, the application SHALL issue no wake call. The wake endpoint SHALL still start a stopped instance. The sweeper SHALL stop a woken instance once it has run for at least 20 minutes. A non-boolean `permanently_closed` value SHALL fail validation.

#### Scenario: Default behavior
- **WHEN** the configuration omits `permanently_closed`
- **THEN** the flag behaves as false; the saved weekday window applies only when scheduled operation is explicitly enabled

#### Scenario: Automatic wake in hours
- **WHEN** `permanently_closed` is true and a visitor loads the page inside the saved opening window
- **THEN** the storefront calls control immediately and shows startup progress until UP is confirmed

#### Scenario: Visitor arrival still wakes the instance
- **WHEN** `permanently_closed` is true and a visitor requests the demo
- **THEN** the wake endpoint starts the instance and the storefront opens once it reports UP

#### Scenario: Woken session is swept off
- **WHEN** `permanently_closed` is true and a woken instance has run for at least 20 minutes
- **THEN** the sweeper stops it, just as it would outside the opening window

#### Scenario: Invalid value
- **WHEN** the configuration contains a non-boolean `permanently_closed`
- **THEN** validation fails with a clear message and the build or deployment stops

