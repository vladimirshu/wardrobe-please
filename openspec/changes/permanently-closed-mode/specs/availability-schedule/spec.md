## MODIFIED Requirements

### Requirement: Weekday opening window

**Problem:** When the service is marked permanently closed, the weekday schedules would still start and stop the instance, contradicting the owner's intent to keep it stopped by default.

**Why it matters:** A permanently-closed demo must stay down until a visitor explicitly starts it, or cost does not stay near zero.

**If left unresolved:** The instance would auto-start every weekday morning despite the flag, silently undoing the closed state and accruing EC2 time.

**Necessity:** 8/10 — the flag has no effect on the recurring schedules unless this requirement is changed.

The system SHALL start the backend instance on the configured opening days at the configured opening time and stop it on those same configured opening days at the configured closing time. The checked-in application configuration SHALL provide the IANA time zone so both schedules follow daylight-saving changes. The current configuration opens Monday to Friday at 08:00 and closes Monday to Friday at 22:00 in Europe/Berlin. Neither recurring start nor recurring stop SHALL run on Saturday or Sunday; the backend SHALL stay stopped by default at weekends, while visitor-triggered wake remains available. When the shared configuration marks the service permanently closed, the recurring start and stop schedules SHALL NOT run at all, and the backend SHALL stay stopped by default while visitor-triggered wake remains available.

#### Scenario: Weekday morning
- **WHEN** it is 08:00 on a Wednesday in the configured zone
- **THEN** the instance is started if it is not already running

#### Scenario: Weekday evening
- **WHEN** it is 22:00 on a configured opening day in the configured zone
- **THEN** the instance is stopped if it is running

#### Scenario: Weekend
- **WHEN** it is Saturday or Sunday and nobody has woken the instance
- **THEN** the instance stays stopped

#### Scenario: Permanently closed weekday
- **WHEN** the configuration marks the service permanently closed and it is 08:00 on a Wednesday in the configured zone
- **THEN** no schedule starts the instance, and it stays stopped until a visitor explicitly starts it

#### Scenario: Missing time zone
- **WHEN** the stack is deployed with a missing or invalid IANA time zone in the application configuration
- **THEN** the deployment fails with a clear message

## ADDED Requirements

### Requirement: Permanently closed mode

**Problem:** The owner wants to park the demo so the backend stays stopped by default and only starts when a visitor explicitly requests it, keeping EC2 cost near zero between uses.

**Why it matters:** It gives one checked-in switch that suspends the automatic opening window on both the storefront and the AWS control plane without removing the on-demand demo.

**If left unresolved:** The demo keeps auto-starting on the weekday schedule, or the owner must hand-edit the schedules separately, risking drift between the storefront and AWS.

**Necessity:** 8/10 — this is the requested feature; without it the change has nothing to ship.

The shared checked-in configuration SHALL support an optional boolean `permanently_closed` that defaults to false. When it is true, the storefront SHALL treat the service as closed at all times and SHALL NOT open silently inside the opening window; it SHALL open only after a visitor's explicit start request through the wake endpoint. The wake endpoint SHALL keep its existing behavior and SHALL still start the instance. The off-hours sweeper SHALL still stop a woken instance once it has run for at least 20 minutes. A non-boolean `permanently_closed` value SHALL fail validation.

#### Scenario: Default behavior
- **WHEN** the configuration omits `permanently_closed`
- **THEN** the service behaves as if it were false and keeps the ordinary weekday opening window

#### Scenario: Storefront stays closed in hours
- **WHEN** `permanently_closed` is true and the time is inside the normal opening window
- **THEN** the storefront shows the availability gate instead of opening silently

#### Scenario: Explicit start still wakes the instance
- **WHEN** `permanently_closed` is true and a visitor requests the demo
- **THEN** the wake endpoint starts the instance and the storefront opens once it reports UP

#### Scenario: Woken session is swept off
- **WHEN** `permanently_closed` is true and a woken instance has run for at least 20 minutes
- **THEN** the sweeper stops it, just as it would outside the opening window

#### Scenario: Invalid value
- **WHEN** the configuration contains a non-boolean `permanently_closed`
- **THEN** validation fails with a clear message and the build or deployment stops
