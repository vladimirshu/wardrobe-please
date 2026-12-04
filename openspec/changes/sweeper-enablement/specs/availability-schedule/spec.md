## MODIFIED Requirements

### Requirement: Deployment-configured schedule enablement
The full deployment SHALL read `schedules_enabled` from its JSON configuration,
default to true when omitted, reject non-boolean values, and explicitly apply it
to the control stack's `SchedulesEnabled` parameter on every deployment. The setting
SHALL control only the weekday start and weekday stop schedules and SHALL be
independent of `stop_after_deploy` and of the sweeper. Fresh direct CDK
deployments SHALL also default to enabled schedules.

#### Scenario: Default enablement
- **WHEN** deployment config omits `schedules_enabled`
- **THEN** deployment explicitly enables weekday start and weekday stop

#### Scenario: Deliberate disablement
- **WHEN** deployment config sets `schedules_enabled` to false
- **THEN** deployment explicitly disables weekday start and weekday stop, including on an existing stack

#### Scenario: Invalid value
- **WHEN** deployment config contains a string instead of a boolean for `schedules_enabled`
- **THEN** deployment fails before any AWS operation

## ADDED Requirements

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
