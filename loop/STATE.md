# EcoBite implementation state

## Goal

Implement pasted text #2 in priority order, starting with role-owned marketplace
screens (M1), while preserving existing features and unrelated worktree changes.

## Task board

| ID | Status | Attempts |
|---|---|---:|
| M1 | done | 2 |
| M2 | in_progress | 3 |
| T1 | done | 1 |
| T2 | in_progress | 1 |
| T3 | pending | 0 |
| T4 | pending | 0 |
| T5 | pending | 0 |
| G1 | pending | 0 |
| T6 | pending | 0 |
| T7 | pending | 0 |
| T8 | pending | 0 |
| T9 | pending | 0 |
| T10 | pending | 0 |

## Iteration log

### Iteration 1 - M1

- Implemented guarded NGO, donor, and admin marketplaces, role-owned dashboard
  entry points and counters, NGO browsing/offers/checkout, donor listing and
  confirmations, and admin deal monitoring/expiry.
- V1: exact `run.bat` Java compile command passed.
- V2: `SchemaUpdater` ran twice against `ecobite_scratch`; pre-existing table
  row counts and SHA-256 snapshots were unchanged.
- V3: `SmokeTest` passed.
- V4: `UiSmokeTest` passed, including role screens and the admin earnings card.
- V5: `run.bat` app JVM remained alive for 20 seconds; stderr was empty.
- `git diff --check` passed.

### Iteration 2 - M1

- V1: exact `run.bat` Java compile command passed.
- V2: `SchemaUpdater` ran twice against `ecobite_scratch`; pre-existing table
  row counts and SHA-256 snapshots were unchanged.
- V3: `SmokeTest` passed.
- V4: `UiSmokeTest` passed, including role screens and the admin earnings card.
- V5: tracked the launched process tree; the EcoBite JVM remained alive for
  20 seconds and stderr was empty. Temporary verifier files were removed.
- M1 has two consecutive green V1-V5 iterations and is complete.

### T1 - Marketplace lifecycle

- Created branch `loop/T1`; compared three lifecycle designs and selected a
  service-owned transactional expiry pass.
- Added lifecycle assertions first and confirmed the expected compile failures
  for reasoned cancellation/withdrawal APIs.
- Implemented atomic human-food/deal expiry, 48-hour waiting and 72-hour
  accepted/payment-pending timeouts, reasoned NGO cancellation and donor
  withdrawal, and the corresponding UI actions.
- Added database and UI smoke assertions and updated the lifecycle guide in
  README. `test\test.bat` passes.
- Verification iteration 1: V1 compile, V2 scratch updater/data preservation,
  V3 database smoke, V4 UI smoke, and V5 20-second app launch all passed.
- Verification iteration 2: V1 compile, V2 scratch updater/data preservation,
  V3 database smoke, V4 UI smoke, and V5 20-second app launch all passed.
- T1 has two consecutive green V1-V5 iterations and is complete.

### T2 - Decimal quantities and restrictive marketplace integrity

- Created branch `loop/T2`, backed up live `ecobite` to the ignored
  `EcoBite/backup/` folder before schema migration, and confirmed the backup is
  non-empty.
- Added test-first integrity assertions; the pre-migration scratch database
  failed as expected because `food.quantity` was DOUBLE.
- Migrated `food.quantity` to DECIMAL(12,2), updated food quantity handling to
  BigDecimal, removed the marketplace floating-point tolerance, changed
  marketplace references to RESTRICT, and added supported-version CHECK
  constraints.
- Added a scratch-only DOUBLE migration probe; two updater runs preserved the
  original rows and rounded the legacy test value to cents.
- The full database, schema-integrity, and UI test suite passes; scratch V2
  checks and `git diff --check` pass. The live schema migration also passes
  against the pre-migration backup.
- V5 passed once (20-second app lifetime, empty stderr), but its second
  iteration did not detect a running JVM and returned empty stdout/stderr.
  Leave T2 in progress until that V5 result is explained and two consecutive
  full V1-V5 iterations are recorded.

### M2 - Admin earnings dashboard

- `AdminMarketplaceFrame` and the admin dashboard card now show paid gross and
  commission, today/month earnings, pending commission, paid count, average and
  current rate, a rolling 30-day chart, top-five donors/NGOs, a detailed deal
  table, date filters, CSV export, and arithmetic reconciliation.
- `ReportService.marketplaceEarnings(start, end)` is the shared snapshot API.
  The current paid timestamp still comes from `marketplace_deals.updated_at`;
  there is no `marketplace_payments` ledger yet.
- M2 remains open for ledger-backed paid timestamps/reconciliation in T3 and
  integration of the shared API into `ReportsFrame` in T4. The earnings export
  button label also still needs to match the required `EXPORT CSV`.
- Partial M2 tests passed via `test\test.bat`; full acceptance awaits T3/T4.

## Test counts

- M1: two consecutive complete V1-V5 verification iterations passed.
- T1: two consecutive complete V1-V5 verification iterations passed.
- `test\test.bat`: passed for the partial M2 implementation. Full M2
  acceptance awaits the payment ledger and T4 report integration.

## Open defects

| Severity | Defect |
|---|---|
| S2 | M2 payment-ledger reconciliation and T4 report integration remain incomplete; details are recorded above. |
