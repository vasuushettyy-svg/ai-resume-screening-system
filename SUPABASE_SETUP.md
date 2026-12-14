# Supabase and Render Setup

This project keeps its existing Spring Security session authentication, BCrypt passwords, screening algorithms, and owner-scoped API checks. Supabase Auth is not used. Local development continues to use SQLite and local directories; the `prod` profile uses Supabase PostgreSQL and private Supabase Storage.

## 1. Create the Supabase project

1. Create a Supabase project and keep its database password in a password manager.
2. In Storage, create these buckets with **Public bucket** turned off:
   - `resumes`
   - `candidate-photos`
3. Do not add public read policies. The application accesses these buckets only from its backend using a server-side Supabase secret key. The key bypasses Storage RLS, so each application API call first loads and checks the requested candidate through the authenticated application user's `owner_id`. Never put this key in HTML, JavaScript, or a public repository.
4. Keep the existing private buckets' file limits compatible with the application: resume uploads are limited to 15 MB per file and photo uploads to 10 MB. The current REST uploader uses standard uploads; Supabase recommends resumable uploads for files above 6 MB. If large resumes fail with your project configuration, configure a compatible upload limit or add TUS resumable upload support before increasing the application limit.

## 2. Configure database migrations

The checked-in Flyway migration is `src/main/resources/db/migration/V1__create_application_schema.sql`. The `prod` Spring profile runs Flyway and Hibernate validates the resulting schema. `ddl-auto=update` is retained only for local SQLite development.

From the Supabase dashboard's **Connect** dialog, choose the **Session pooler** and its JDBC connection details. Render Free services use ephemeral local filesystems, and the Supabase shared session pooler is the IPv4-compatible pooler option. Put the password in `DB_PASSWORD`, not in a committed file. Include `sslmode=require` in `DB_URL`; the production Hikari profile also requires SSL.

Configure these variables in Render's environment settings:

| Variable | Value |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `prod` |
| `DB_URL` | JDBC Session Pooler URL, e.g. `jdbc:postgresql://<pooler-host>:5432/postgres?sslmode=require` |
| `DB_USERNAME` | Username copied from Supabase Connect, commonly `postgres.<project-ref>` for the pooler |
| `DB_PASSWORD` | Supabase database password |
| `SUPABASE_URL` | `https://<project-ref>.supabase.co` |
| `SUPABASE_SECRET_KEY` | Supabase server-side `sb_secret_...` key (or legacy service-role JWT during key transition) |
| `SESSION_COOKIE_SECURE` | `true` |

The secret key must be a Render secret, not a checked-in `render.yaml` value. `render.yaml` declares the required secret names with `sync: false`. Render supplies `PORT`; `server.port=${PORT:8080}` uses it.

On the first deployment to an empty Supabase `public` schema, Flyway applies V1 automatically when the app starts. It does not drop or clean schemas (`spring.flyway.clean-disabled=true`). Do not point this initial migration at a database containing unrelated tables. Verify the Supabase schema and Flyway history before production cutover.

## 3. Deploy on Render

The existing Docker build remains in place and continues to build with Java 17. Connect the existing repository to Render, keep the service on the Docker runtime and Free plan, and configure the variables above before starting the service. The production profile runs Flyway and validates the schema at startup; check the Render logs for a successful PostgreSQL connection and completed schema validation. Do not switch the live service until the database migration and storage upload have been verified. Deployments are manual; this repository change does not trigger a deployment.

## 4. Run locally

The default profile is `local`, so the existing SQLite/local file workflow remains the default:

```powershell
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```

To run the app against Supabase from PowerShell, set the same values as Render without committing them:

```powershell
$env:SPRING_PROFILES_ACTIVE = 'prod'
$env:DB_URL = 'jdbc:postgresql://<pooler-host>:5432/postgres?sslmode=require'
$env:DB_USERNAME = 'postgres.<project-ref>'
$env:DB_PASSWORD = '<database-password>'
$env:SUPABASE_URL = 'https://<project-ref>.supabase.co'
$env:SUPABASE_SECRET_KEY = '<server-side-secret-key>'
$env:SESSION_COOKIE_SECURE = 'true'
.\mvnw.cmd spring-boot:run
```

Do not use placeholder values literally. A Supabase secret key beginning `sb_secret_` is sent only in the `apikey` header. A legacy service-role JWT is sent in both `apikey` and `Authorization` headers by the storage client.

## 5. Migrate existing SQLite rows and files

The migration tool is explicit and is not called during normal startup. It reads SQLite in read-only mode, uploads resume/photo objects into the corresponding private buckets, imports all five tables while preserving IDs and BCrypt hashes, resets PostgreSQL identity sequences, checks object hashes, and writes `supabase-migration-report.json`. Existing SQLite files and local uploads are never deleted.

### Before migration

1. Stop writes to the source application and make a consistent backup of `data/resume_screening.db`, `data/uploads/`, and `data/photos/`. Keep a second copy somewhere outside the project folder.
2. Confirm every local file referenced by a candidate row is available to the migration process. The tool fails before importing rows if a referenced resume/photo is missing or a stored resume hash does not match the bytes.
3. Create an empty Supabase database project/schema for this migration. Configure the variables above and start the app once with the `prod` profile so Flyway creates the schema; stop it after startup is verified.
4. Inspect ownerless legacy rows. By default, they remain unowned and are reported; they are **not** assigned to whichever user registers first. If the rows belong to one known existing user, set `MIGRATION_LEGACY_OWNER_ID` to that user's preserved ID explicitly.

### Dry run and import

Run from the project root. The source database URL is read-only by default and can be changed with `SQLITE_SOURCE_URL`.

```powershell
$env:SQLITE_SOURCE_URL = 'jdbc:sqlite:file:./data/resume_screening.db?mode=ro'
$env:DB_URL = 'jdbc:postgresql://<pooler-host>:5432/postgres?sslmode=require'
$env:DB_USERNAME = 'postgres.<project-ref>'
$env:DB_PASSWORD = '<database-password>'
$env:SUPABASE_URL = 'https://<project-ref>.supabase.co'
$env:SUPABASE_SECRET_KEY = '<server-side-secret-key>'
$env:MIGRATION_DRY_RUN = 'true'
.\mvnw.cmd -q -Dexec.mainClass=com.resumescreening.migration.SqliteToSupabaseMigration exec:java
```

Review `supabase-migration-report.json`. A dry run verifies source files/hashes and target row conflicts without uploading or inserting. Fix any conflicts or missing files, then run the authorized copy:

```powershell
$env:MIGRATION_DRY_RUN = 'false'
$env:CONFIRM_DATA_MIGRATION = 'MIGRATE_SQLITE_TO_SUPABASE'
# Optional, only after confirming the intended legacy account ID:
# $env:MIGRATION_LEGACY_OWNER_ID = '1'
.\mvnw.cmd -q -Dexec.mainClass=com.resumescreening.migration.SqliteToSupabaseMigration exec:java
```

The migration refuses to overwrite a target row with different data. Retrying uses deterministic object keys: an existing object is reused only when its downloaded SHA-256 matches the source bytes. Database rows are imported in a transaction. If that transaction fails after object upload, the same command can safely retry the verified objects. Inspect the final report before switching the Render web service to the `prod` profile.

## 6. Data access and privacy

- Candidate, job, screening, dashboard, chatbot, history, and CSV routes continue using the signed-in application user's owner ID.
- Candidate resume/photo object keys are generated by the backend and stored in the candidate row. The photo endpoint remains `/api/candidates/{id}/photo` and checks candidate ownership before reading a private photo.
- The Storage secret key bypasses Storage RLS. The backend is therefore the only Storage client, and application-level owner checks must not be removed. Supabase's private-bucket setting prevents public object URLs from working.
- No resume download endpoint existed before this migration; this change does not add one.
- File and database operations cannot share one atomic transaction. Uploads use unique keys and failed database writes trigger cleanup attempts. Candidate deletion removes database references first and then removes objects; a logged Storage failure can leave an orphaned object, which must be removed after review.

## 7. Free-tier limits and Render behavior

The code does not require a paid Render disk or a paid Supabase plan, but a permanent total cost of zero is not guaranteed. Supabase Free currently lists 500 MB database size, 1 GB Storage, and 5 GB egress; free projects can pause after one week of inactivity. Render Free web services sleep when idle and their local files are ephemeral, which is why SQLite/uploads must not be production storage. Usage beyond free limits, plan changes, taxes, and optional external APIs can affect cost. Monitor both providers' usage and billing pages. See [Supabase billing and quotas](https://supabase.com/docs/guides/platform/billing-on-supabase), [Supabase Free plan](https://supabase.com/pricing), and [Render Free service limitations](https://render.com/docs/free).

## Troubleshooting

- **PostgreSQL connection refused/timeouts:** confirm `DB_URL`, username, and password match the Supabase **Session pooler** details and that the URL contains `sslmode=require`.
- **Flyway fails because a table exists:** the target schema is not empty or has unmanaged tables. Back up and inspect it; do not drop tables to force startup.
- **Hibernate schema validation fails:** compare actual schema with V1 and the JPA entities. Add a reviewed Flyway migration; do not switch production to `ddl-auto=update`.
- **Storage returns 401/403:** confirm the secret key is active and is configured only on the server. New `sb_secret_` keys belong in `apikey`, not a Bearer JWT header. Confirm the two bucket names are exact and private.
- **Storage returns not found:** confirm the object key in the candidate row matches its object in the corresponding bucket. Check the migration report and do not expose a public URL as a workaround.
- **Migration stops on missing files or mismatched hashes:** restore the original local file from backup, verify it, and rerun the dry run.
- **Migration refuses a target ID:** compare both records. The tool deliberately refuses to replace differing target data; reconcile the conflict manually in a staging copy first.
- **Free project is paused or a quota is reached:** resume it in the Supabase dashboard and review current plan limits before resuming service writes.
