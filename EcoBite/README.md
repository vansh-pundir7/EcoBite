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

The sign-in screen has separate **Admin Login** and **User Login** tabs. Use the `admin` account only on Admin Login; use `ngo1` or `donor1` on User Login. The user tab contains account creation and password-reset guidance. Logging out returns to the last selected tab.

## Role guide

- **ADMIN:** Review and approve, reject, or cancel NGO requests; manage food and animal-food review; assign food to shelters; manage accounts; and view reports and the activity log.
- **NGO:** Find available human food, submit requests, cancel pending requests, view request history and admin notes, and check notifications.
- **DONOR:** Add surplus food, track the status and recipient of donations, view donation history, and check notifications.
- **All roles:** Edit profile details, change a password, read Help & About, and receive automatic sign-out after 15 minutes without activity. Password resets are handled by an administrator.

After five incorrect password attempts for the same username, sign-in is locked for 30 seconds. A reset password is temporary and must be changed at the next sign-in.

## Food status lifecycle

- New donations start as `AVAILABLE`.
- An NGO request moves human food to `REQUESTED`. Approval completes the request and food; rejection returns the food to `AVAILABLE`.
- Expired available human food moves to `ANIMAL_REVIEW`. An administrator can mark it safe for animals (`ANIMAL` + `AVAILABLE`) or discard it.
- Available animal food can be assigned to a shelter. The assignment is recorded and the food becomes `COMPLETED`.

## Tests

Run `test\test.bat` on Windows or `sh test/test.sh` on Linux/macOS. The database smoke test covers validation, account and role rules, lockout, scoped workflows, notifications, reports, legacy food flows, and CSV escaping. The UI smoke test constructs each role's screens and checks for constructor and startup SQL errors; it reports a clear skip when no graphical display is available. Tests remove only the rows they create, so run them against a development database.

## Screenshots

Add screenshots of sign-in, administrator, NGO, donor, food-list, and history screens here.

## Known limitations and future scope

- The schema has no discard timestamp, so the discarded-food report uses the food's prepared date for its date range.
- Help & About uses a generic project-team label; add the actual team member names before presenting.
- Add screenshots and consider a separate discard timestamp and report export enhancements in a future version.
