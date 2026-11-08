# EcoBite

EcoBite is a Java 17 Swing desktop app for rescuing surplus food. It supports administrator, NGO, and donor accounts, and tracks donations, NGO requests, animal-food review, shelter assignments, notifications, and activity history.

## Setup

1. Install Java 17 and MySQL. Keep `lib/mysql-connector-j-8.4.0.jar` beside the project files.
2. Copy `db.properties.example` to `db.properties` and set `jdbc.url`, `jdbc.user`, and `jdbc.password`. Do not commit this local credentials file.
3. For a fresh install, run `database.sql` in MySQL Workbench. It creates the schema and sample food.
4. For an existing install, back up the database before the first launch of this version. Set up `db.properties`; the app checks and applies missing schema changes safely at startup. `migration.sql` documents this automatic migration path.
5. Run `run.bat` on Windows or `./run.sh` on Linux/macOS. The app creates the default `admin` / `admin123` account if it does not already exist.

The following seeded accounts are **demo-only**. Change their passwords or deactivate them before using a real deployment:

| Role | Username | Password |
|---|---|---|
| ADMIN | `admin` | `admin123` |
| NGO | `ngo1` | `ngo12345` |
| DONOR | `donor1` | `donor12345` |

New NGO and donor accounts can also be created from the Sign Up link. Sign-up cannot create an administrator account.

The sign-in screen has separate **Admin Login**, **NGO Login**, and **Donor Login** options. Use each account only with its matching option. NGO and donor sign-in include account creation and password-reset guidance. Logging out returns to the last selected option.

## Role guide

- **ADMIN:** Review NGO requests; manage food and animal-food review; assign food to shelters; set marketplace commission (default 10%, configurable from 0-50%); monitor marketplace bargains, sales, and commission; manage accounts; and view reports and the activity log. Bargaining remains between NGOs and donors.
- **NGO:** View available human and animal-food listings. Browse all, human, or animal donor listings; request available human food; bargain on priced or free donor listings; choose simulated-online or offline checkout; track purchases, view bargain messages, and receive notifications. Animal-food assignment remains admin-managed.
- **DONOR:** View shared human and animal-food listings, donate either food type, optionally list donations with an INR-per-KG asking price, bargain with NGOs, confirm offline payments, and track sales, proceeds, donation history, and notifications.
- **All roles:** Edit profile details, change a password, read Help & About, and receive automatic sign-out after 15 minutes without activity. Password resets are handled by an administrator.

The admin marketplace earnings report is labeled **Demo payments**. Its validated date range filters deal rows and paid totals by payment-recorded date (creation date for unpaid deals). The dashboard and report summarize paid commission, today/month earnings, pending commission, gross sales, donor proceeds, paid-deal count, average/current commission rates, a rolling 30-day chart, top donors and NGOs, CSV export, and reconciliation.

After five incorrect password attempts for the same username, sign-in is locked for 30 seconds. A reset password is temporary and must be changed at the next sign-in.

## Food status lifecycle

- New donations start as `AVAILABLE`.
- An NGO request moves human food to `REQUESTED`. Approval completes the request and food; rejection returns the food to `AVAILABLE`.
- Expired available human food moves to `ANIMAL_REVIEW`. An administrator can mark it safe for animals (`ANIMAL` + `AVAILABLE`) or discard it.
- Available animal food can be assigned by an administrator to a shelter. The assignment is recorded and the food becomes `COMPLETED`.
- Paid marketplace bargains reduce the available quantity. The accepted commission rate is recorded for each deal, and donor proceeds are the sale total less commission.
- Open bargains close with a reasoned thread message and notifications if their human food expires. Offers expire after 48 hours without a response; accepted or payment-pending deals expire after 72 hours. NGOs can cancel their accepted/payment-pending deals, and donors can withdraw any unpaid deal, with a reason recorded in the thread.
- Food quantity is stored as `DECIMAL(12,2)`. Marketplace deals and participants cannot be deleted while referenced; nonnegative quantity/price and valid commission checks are enforced on database versions that support CHECK constraints.
- Marketplace payments are coursework-demo records only: “Demo online” is simulated, while offline payments require donor confirmation. Neither option processes real money or stores payment credentials.

## Tests

Run `test\test.bat` on Windows or `sh test/test.sh` on Linux/macOS. The database smoke test covers validation, account and role rules, lockout, scoped workflows, notifications, reports, legacy food flows, decimal quantity rounding, bargain reservations, cancellation/withdrawal reasons, deal timeouts and food-expiry closure, commission splits, checkout, earnings date filtering and reconciliation, 30-day reporting, and CSV escaping. The marketplace integrity test checks DECIMAL precision, restrictive foreign keys, and supported CHECK constraints. The UI smoke test constructs each role's screens and checks for constructor and startup SQL errors; it reports a clear skip when no graphical display is available. Tests remove only the rows they create, so run them against a development database.

## Screenshots

Add screenshots of sign-in, administrator, NGO, donor, food-list, and history screens here.

## Known limitations and future scope

- The schema has no discard timestamp, so the discarded-food report uses the food's prepared date for its date range.
- Help & About uses a generic project-team label; add the actual team member names before presenting.
- Add screenshots and consider a separate discard timestamp and report export enhancements in a future version.
