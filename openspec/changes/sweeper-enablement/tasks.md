## 1. Deployment configuration

- [x] 1.1 Add `sweeper_enabled: true` to `infra/deploy.config.example.json`
- [x] 1.2 Validate `sweeper_enabled` in `infra/scripts/deploy.py` and pass `WardrobeControlPlane:SweeperEnabled`

## 2. Control plane

- [x] 2.1 Add the `SweeperEnabled` parameter and `SweeperActive` condition to `infra/lib/control-plane-stack.ts`; gate only the sweeper schedule with it
- [x] 2.2 Extend `infra/test/control-plane.test.ts` and `infra/test/test_deploy.py`

## 3. Documentation and specs

- [x] 3.1 Update `infra/RUNBOOK.md` (deploy flags are not depicted in `docs/architecture.md`, so no change there)
- [x] 3.2 Sync the delta spec into the main `availability-schedule` specification
