## 1. Shared configuration and frontend

- [x] 1.1 Add `permanently_closed: false` to `wardrobe-fe/src/config/opening-hours.json` and document the field in `wardrobe-fe/README.md`
- [x] 1.2 Extend `wardrobe-fe/src/gate/schedule.ts` (`ScheduleConfig` and `parseSchedule`) to read and validate `permanently_closed`
- [x] 1.3 Update `wardrobe-fe/src/gate/useAvailabilityGate.ts` to always take the control (wake) path when closed
- [x] 1.4 Update `wardrobe-fe/src/gate/AvailabilityPanel.tsx` to hide the opening-hours line when closed
- [x] 1.5 Extend the gate unit tests (`schedule.test.ts`, `useAvailabilityGate.test.tsx`, `AvailabilityPanel.test.tsx`)

## 2. AWS control plane

- [x] 2.1 Extend `infra/lib/opening-hours.ts` (interface, validation, `isOpen` returns false when closed, `readOpeningHours`)
- [x] 2.2 Update `infra/lib/control-plane-stack.ts` to skip the Start/Stop schedules when closed and keep the sweeper
- [x] 2.3 Extend `infra/test/sweeper.test.ts` and `infra/test/control-plane.test.ts` for the new field and closed behaviour

## 3. Documentation

- [x] 3.1 Update `docs/architecture.md` schedule description and `infra/RUNBOOK.md` to mention `permanently_closed`
- [x] 3.2 Sync the delta spec into the main `availability-schedule` specification
