# Start the PayFlow + GalaxyHub stack by hand (Windows 11)

This guide takes you from a fresh Windows 11 laptop to a running PayFlow + GalaxyHub demo, **by hand**,
one step at a time. You will not use the project scripts until the last section. Every manual step below
copies what those scripts do, so when you run the scripts later you will know what happens inside them.

All commands are **PowerShell**. Run them in Windows PowerShell or PowerShell 7.

Conventions:
- `$env:STACK_ROOT` is your workspace folder (for example `C:\Projects\july` or `C:\Projects\july-test`).
  Both repos live inside it. You set it once in step 3, and every command below uses it.
- A text like `<random-hex>` is a placeholder. Never paste a real secret into a document, chat or commit.

---

## 1. What you will run

Two separate companies run on one laptop:

- **PayFlow**: a Stripe-like payments company. It has 7 components.
- **GalaxyHub**: a phone shop and PayFlow's first merchant. It has 2 components.

| # | Component | Tech | Port | Folder | Health check |
|---|---|---|---|---|---|
| 1 | merchant-service | Spring Boot (Java 21) | 8101 | `payflow\services\merchant-service` | http://127.0.0.1:8101/actuator/health |
| 2 | ledger-service | Spring Boot | 8103 | `payflow\services\ledger-service` | http://127.0.0.1:8103/actuator/health |
| 3 | fraud-service | FastAPI (Python 3.12) | 8105 | `payflow\fraud-service` | http://127.0.0.1:8105/health |
| 4 | analytics-service | FastAPI | 8104 | `payflow\analytics-service` | http://127.0.0.1:8104/health |
| 5 | payment-service | Spring Boot | 8102 | `payflow\services\payment-service` | http://127.0.0.1:8102/actuator/health |
| 6 | payflow-gateway | Spring Boot | 8100 | `payflow\services\gateway` | http://127.0.0.1:8100/actuator/health |
| 7 | payflow-web (checkout, merchant dashboard, admin) | Next.js 16 | 3100 | `payflow\web` | http://localhost:3100/ |
| 8 | galaxyhub-api | Spring Boot | 8080 | `galaxyhub\api` | http://127.0.0.1:8080/actuator/health |
| 9 | galaxyhub-web (the shop) | Next.js 16 | 3000 | `galaxyhub\web` | http://localhost:3000/ |
| - | PostgreSQL 17 | database | 5432 | local install | `psql` |

The numbers in the first column are the start order (section 6).

**How it fits together**

- A customer shops on **galaxyhub-web (3000)**. It forwards `/api/*` to **galaxyhub-api (8080)**.
- At checkout, galaxyhub-api calls the **PayFlow gateway (8100)** with its secret API key (`sk_test_...`).
  It gets back a hosted checkout URL on **payflow-web (3100)**.
- The customer pays on payflow-web. Behind it, the gateway routes to **payment-service**. Payment-service
  asks **fraud-service** for a decision (rules, then scoring, then AI). It then notifies **ledger-service**,
  **analytics-service** and the merchant's webhook (`http://localhost:8080/api/webhooks/payflow`).
- After a successful payment the browser goes back to GalaxyHub's order result page automatically.
- Each PayFlow service has its own schema and its own database role in the `payflow` database.
  GalaxyHub uses its own database, `galaxyhub`, with the schema `shop`.

Money is always stored in **paise** (₹1 = 100 paise). There are no fees, no tax and no refunds.

---

## 2. Prerequisites

Open **PowerShell as Administrator** for the installs (right-click, then *Run as administrator*).

| Tool | Version used by the project | Why it is needed |
|---|---|---|
| Git | 2.4x or later | clone the two repos |
| Java JDK | **21** (Eclipse Temurin) | run the 5 Spring Boot services |
| Maven | **3.9.x** (3.9.11 used) | build the Java services |
| Python | **3.12** | run fraud-service and analytics-service |
| Node.js | **24** | run the two Next.js web apps |
| PostgreSQL | **17** | the databases |

### 2.1 Git, Java 21, Python 3.12, Node 24

```powershell
winget install -e --id Git.Git
winget install -e --id EclipseAdoptium.Temurin.21.JDK
winget install -e --id Python.Python.3.12
winget install -e --id OpenJS.NodeJS.24
```

> Use `OpenJS.NodeJS.24`, not `OpenJS.NodeJS.LTS`. The LTS package now installs a newer major version than 24.

Allow long paths once. Deep `node_modules` folders can hit the old 260-character limit on Windows.

```powershell
git config --global core.longpaths true
```

### 2.2 Maven 3.9.11

Maven has no winget package, so download the official zip and add its `bin` folder to your PATH:

```powershell
New-Item -ItemType Directory -Force C:\tools | Out-Null
Invoke-WebRequest https://archive.apache.org/dist/maven/maven-3/3.9.11/binaries/apache-maven-3.9.11-bin.zip -OutFile $env:TEMP\maven.zip
Expand-Archive $env:TEMP\maven.zip -DestinationPath C:\tools -Force
# Add to the USER PATH permanently (takes effect in NEW terminals)
[Environment]::SetEnvironmentVariable("Path", [Environment]::GetEnvironmentVariable("Path", "User") + ";C:\tools\apache-maven-3.9.11\bin", "User")
```

### 2.3 PostgreSQL 17 (superuser `postgres` / password `postgres`, local demo only)

```powershell
winget install -e --id PostgreSQL.PostgreSQL.17 --accept-package-agreements --accept-source-agreements --override "--mode unattended --superpassword postgres --serverport 5432"
```

The installer does **not** add `psql.exe` to PATH. Add it yourself:

```powershell
[Environment]::SetEnvironmentVariable("Path", [Environment]::GetEnvironmentVariable("Path", "User") + ";C:\Program Files\PostgreSQL\17\bin", "User")
```

**Why:** the project scripts search `C:\Program Files\PostgreSQL\*\bin` for `psql.exe` themselves. In this
manual guide you type `psql` directly, so it has to be on your PATH.

### 2.4 Verify everything

**Close every terminal and open a new one.** PATH changes only apply to new windows. Then run:

```powershell
git --version              # git version 2.x
java -version              # openjdk version "21.x" ... Temurin
mvn -v                     # Apache Maven 3.9.11 ... Java version: 21.x
py -3.12 --version         # Python 3.12.x
node -v                    # v24.x
npm -v
psql --version             # psql (PostgreSQL) 17.x
Get-Service postgresql*    # Status should be Running
```

If `mvn -v` shows a Java version other than 21, set `JAVA_HOME` to the Temurin 21 folder (for example
`C:\Program Files\Eclipse Adoptium\jdk-21...`) and open a new terminal.

Hardware: 16 GB RAM is recommended because 9 processes run at once. You also need about 3 GB of free disk.

---

## 3. Get the code

First choose your workspace folder and remember it, for this window and for every new window you open later:

```powershell
$root = "C:\Users\devopsuser\Downloads\Project\PayflowApp-S1"      # change to the folder you want
[Environment]::SetEnvironmentVariable("STACK_ROOT", $root, "User")   # new windows get it
$env:STACK_ROOT = $root                                               # this window gets it now
```

Windows opened **before** this command don't see `STACK_ROOT`, so close them. Check with `$env:STACK_ROOT` in any window.
If it prints nothing, every `$env:STACK_ROOT\...` path below becomes `C:\...` and the step fails, so run the
two lines above again in that window.

```powershell
New-Item -ItemType Directory -Force $env:STACK_ROOT | Out-Null
cd $env:STACK_ROOT
git clone https://dev.azure.com/bharathreddy3297/NetFlix/_git/payflow payflow
git clone https://dev.azure.com/bharathreddy3297/NetFlix/_git/GalaxyHub galaxyhub
git -C payflow checkout main
git -C galaxyhub checkout main
```

**Why side by side:** PayFlow's seeding step writes into `..\galaxyhub\.env`, so the two folders must sit next
to each other. Also keep the path short and free of spaces, because long paths break `node_modules` on Windows.

---

## 4. Create the databases by hand (psql)

This section does exactly what `payflow\database\setup-database.ps1` and `galaxyhub\database\setup-database.ps1`
do. It creates **roles, databases, schemas, grants and search_path only. It creates no tables.**

The model being taught is **database isolation**. Every PayFlow service gets its own schema and its own login
role. The role owns only its own schema, so merchant-service cannot even read payment-service's tables.

| Service | Schema | Role | Password (LOCAL DEV ONLY) |
|---|---|---|---|
| merchant-service | `merchant` | `pf_merchant` | `pf_merchant_dev` |
| payment-service | `payment` | `pf_payment` | `pf_payment_dev` |
| ledger-service | `ledger` | `pf_ledger` | `pf_ledger_dev` |
| fraud-service | `fraud` | `pf_fraud` | `pf_fraud_dev` |
| analytics-service | `analytics` | `pf_analytics` | `pf_analytics_dev` |
| galaxyhub-api | `shop` (DB `galaxyhub`) | `gh_app` | `gh_app_dev` |

These passwords are not in `.env`. They are the built-in defaults in each service's config, for example
`DB_PASSWORD:pf_merchant_dev` in `application.yml` and `db_password = "pf_fraud_dev"` in `settings.py`.
They are for a local demo only. Never reuse them anywhere else.

Each database exists twice: `payflow` / `galaxyhub` for the running app, and `payflow_test` / `galaxyhub_test`
for the automated tests. That way the tests never touch your demo data.

### 4.1 Connect as the superuser

```powershell
$env:PGPASSWORD = "postgres"     # only for this terminal session
psql -h localhost -U postgres -d postgres -c "SELECT version();"
```

### 4.2 PayFlow roles (run once, in database `postgres`)

```powershell
@'
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'pf_merchant')  THEN CREATE ROLE pf_merchant  LOGIN PASSWORD 'pf_merchant_dev';  ELSE ALTER ROLE pf_merchant  LOGIN PASSWORD 'pf_merchant_dev';  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'pf_payment')   THEN CREATE ROLE pf_payment   LOGIN PASSWORD 'pf_payment_dev';   ELSE ALTER ROLE pf_payment   LOGIN PASSWORD 'pf_payment_dev';   END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'pf_ledger')    THEN CREATE ROLE pf_ledger    LOGIN PASSWORD 'pf_ledger_dev';    ELSE ALTER ROLE pf_ledger    LOGIN PASSWORD 'pf_ledger_dev';    END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'pf_fraud')     THEN CREATE ROLE pf_fraud     LOGIN PASSWORD 'pf_fraud_dev';     ELSE ALTER ROLE pf_fraud     LOGIN PASSWORD 'pf_fraud_dev';     END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'pf_analytics') THEN CREATE ROLE pf_analytics LOGIN PASSWORD 'pf_analytics_dev'; ELSE ALTER ROLE pf_analytics LOGIN PASSWORD 'pf_analytics_dev'; END IF;
END $$;
'@ | psql -v ON_ERROR_STOP=1 -X -h localhost -U postgres -d postgres
```

**Why `DO ... IF NOT EXISTS`:** PostgreSQL has no `CREATE ROLE IF NOT EXISTS`. This block makes the step safe to run again.

### 4.3 PayFlow databases and schemas (`payflow` and `payflow_test`)

`CREATE DATABASE` must run on its own (it cannot run inside a transaction block). It fails if the database
already exists, which is fine on a fresh laptop.

```powershell
foreach ($db in "payflow", "payflow_test") {
  psql -v ON_ERROR_STOP=1 -X -h localhost -U postgres -d postgres -c "CREATE DATABASE $db ENCODING 'UTF8';"

  @"
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT CONNECT ON DATABASE $db TO pf_merchant;
CREATE SCHEMA IF NOT EXISTS merchant AUTHORIZATION pf_merchant;
ALTER ROLE pf_merchant IN DATABASE $db SET search_path = merchant;
GRANT CONNECT ON DATABASE $db TO pf_payment;
CREATE SCHEMA IF NOT EXISTS payment AUTHORIZATION pf_payment;
ALTER ROLE pf_payment IN DATABASE $db SET search_path = payment;
GRANT CONNECT ON DATABASE $db TO pf_ledger;
CREATE SCHEMA IF NOT EXISTS ledger AUTHORIZATION pf_ledger;
ALTER ROLE pf_ledger IN DATABASE $db SET search_path = ledger;
GRANT CONNECT ON DATABASE $db TO pf_fraud;
CREATE SCHEMA IF NOT EXISTS fraud AUTHORIZATION pf_fraud;
ALTER ROLE pf_fraud IN DATABASE $db SET search_path = fraud;
GRANT CONNECT ON DATABASE $db TO pf_analytics;
CREATE SCHEMA IF NOT EXISTS analytics AUTHORIZATION pf_analytics;
ALTER ROLE pf_analytics IN DATABASE $db SET search_path = analytics;
REVOKE CONNECT ON DATABASE $db FROM PUBLIC;
"@ | psql -v ON_ERROR_STOP=1 -X -h localhost -U postgres -d $db
}
```

What each line teaches:
- `REVOKE ALL ON SCHEMA public FROM PUBLIC`: nobody may put tables in the shared `public` schema.
- `CREATE SCHEMA ... AUTHORIZATION pf_x`: the service role **owns** its schema, so it can create its own tables
  there and nowhere else.
- `ALTER ROLE ... IN DATABASE ... SET search_path`: unqualified table names resolve to the service's own schema.
- `GRANT CONNECT` to each role, then `REVOKE CONNECT ... FROM PUBLIC`: only the five service roles (and the
  superuser) can connect.

### 4.4 GalaxyHub role, databases and schema

```powershell
@'
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'gh_app') THEN
    CREATE ROLE gh_app LOGIN PASSWORD 'gh_app_dev';
  ELSE
    ALTER ROLE gh_app LOGIN PASSWORD 'gh_app_dev';
  END IF;
END $$;
'@ | psql -v ON_ERROR_STOP=1 -X -h localhost -U postgres -d postgres

foreach ($db in "galaxyhub", "galaxyhub_test") {
  psql -v ON_ERROR_STOP=1 -X -h localhost -U postgres -d postgres -c "CREATE DATABASE $db OWNER gh_app ENCODING 'UTF8';"
  psql -v ON_ERROR_STOP=1 -X -h localhost -U postgres -d $db -c "CREATE SCHEMA IF NOT EXISTS shop AUTHORIZATION gh_app; ALTER ROLE gh_app IN DATABASE $db SET search_path = shop; REVOKE CONNECT ON DATABASE $db FROM PUBLIC; GRANT CONNECT ON DATABASE $db TO gh_app;"
}
```

GalaxyHub is a **separate company**, so it gets a separate database (not just a separate schema).

### 4.5 Verify

```powershell
psql -h localhost -U postgres -d postgres -P pager=off -c "\l"         # payflow, payflow_test, galaxyhub, galaxyhub_test
psql -h localhost -U postgres -d payflow -c "\dn"                       # merchant, payment, ledger, fraud, analytics
$env:PGPASSWORD = "pf_merchant_dev"
psql -h localhost -U pf_merchant -d payflow -c "SHOW search_path;"      # merchant
$env:PGPASSWORD = "postgres"
```

### 4.6 Where do the tables come from?

Tables are created by **migrations that run automatically when each service starts**. You do not run any
migration command by hand.

| Service | Tool | Migration files | How it runs |
|---|---|---|---|
| merchant / payment / ledger | Flyway | `src\main\resources\db\migration\V1__*.sql` | Spring Boot runs Flyway at startup into its schema (`spring.flyway.schemas`), then Hibernate checks the tables (`ddl-auto: validate`) |
| galaxyhub-api | Flyway | `api\src\main\resources\db\migration\V1__init.sql` | same, schema `shop`. Products are then upserted from `seed\products.json` (`GALAXYHUB_SEED`, default `true`) |
| fraud / analytics | Alembic | `alembic\versions\0001_*.py` | `app\main.py` runs `alembic upgrade head` in the FastAPI startup (lifespan), because `run_migrations` defaults to `True` (env `RUN_MIGRATIONS`) |

You *can* run `.\.venv\Scripts\python.exe -m alembic upgrade head` in a Python service folder, but you
don't have to. The service already does it when it starts.

### 4.7 Optional: start again from a clean database (NOT part of first-time setup)

> **Skip this on your first setup and go to section 5.** Use it only later, when you want to wipe the demo
> data and start over.

This is the manual version of `-Reset`. It **deletes all four databases** (the roles stay). Stop all services
first. Afterwards, run 4.3 and the database loop in 4.4 again to recreate them.

```powershell
foreach ($db in "payflow", "payflow_test", "galaxyhub", "galaxyhub_test") {
  psql -X -h localhost -U postgres -d postgres -c "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '$db' AND pid <> pg_backend_pid();"
  psql -X -h localhost -U postgres -d postgres -c "DROP DATABASE IF EXISTS $db;"
}
# then repeat 4.3 and 4.4 (the roles survive)
```

---

## 5. Create the environment files by hand

There is **one `.env` file per repo, at the repo root**. It is gitignored. Never commit it, never print it
and never paste its values anywhere.

- Spring services load it via `spring.config.import` (`../../.env`, `../.env` or `.env`, whichever exists
  relative to the folder they start in).
- Python services load it via pydantic-settings (`env_file=("../.env", ".env")`).

**Important:** write the file as **UTF-8 without BOM**. In Windows PowerShell 5.1, `Out-File` adds a BOM
and `Set-Content` uses ANSI by default. A BOM makes Java and Python misread the first key. The scripts use
`[System.IO.File]::WriteAllLines(..., UTF8Encoding($false))`, and so does this guide.

### 5.1 Secret generators (same method as `init-env.ps1`)

Paste these two functions into your PowerShell window. They use the OS cryptographic random generator, just
like the script. **Do not** use `Get-Random`, because it is not cryptographically secure.

```powershell
function New-Secret([int]$bytes = 32) {
  $b = New-Object byte[] $bytes
  [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
  return $b
}
function New-HexSecret([int]$bytes = 32) { -join ((New-Secret $bytes) | ForEach-Object { $_.ToString("x2") }) }
```

### 5.2 `payflow\.env`

```powershell
$lines = @(
  "# PayFlow local environment - DO NOT COMMIT.",
  "PAYFLOW_INTERNAL_TOKEN=$(New-HexSecret 32)",
  "PAYFLOW_JWT_SECRET=$(New-HexSecret 48)",
  "PAYFLOW_API_KEY_PEPPER=$(New-HexSecret 32)",
  "PAYFLOW_DATA_KEY=$([Convert]::ToBase64String((New-Secret 32)))",
  "PAYFLOW_DEV_MODE=true",
  "PAYFLOW_CHECKOUT_BASE_URL=http://localhost:3100",
  "PAYMENT_EXPIRY_MINUTES=15",
  "PENDING_RESOLVE_SECONDS=30",
  "FRAUD_TIMEOUT_SECONDS=10",
  "ADMIN_BOOTSTRAP_EMAIL=admin@payflow.local",
  "ADMIN_BOOTSTRAP_PASSWORD=Admin@12345",
  "PAYFLOW_DB_HOST=localhost",
  "PAYFLOW_DB_PORT=5432",
  "PAYFLOW_DB_NAME=payflow",
  "FRAUD_PROVIDER=mock",
  "AI_TIMEOUT_SECONDS=5",
  "OPENAI_API_KEY=",
  "OPENAI_MODEL=gpt-5.4-mini",
  "AZURE_OPENAI_ENDPOINT=",
  "AZURE_OPENAI_API_KEY=",
  "AZURE_OPENAI_DEPLOYMENT="
)
[System.IO.File]::WriteAllLines("$env:STACK_ROOT\payflow\.env", $lines, (New-Object System.Text.UTF8Encoding($false)))
```

The result looks like this, with placeholders shown here instead of values:

| Key | Value | What it is for |
|---|---|---|
| `PAYFLOW_INTERNAL_TOKEN` | `<64 hex chars>` | shared token that the gateway adds as `X-Internal-Token`. Every service rejects `/api/**` and `/internal/**` calls without it |
| `PAYFLOW_JWT_SECRET` | `<96 hex chars>` | HS256 signing key for portal logins (merchant-service signs, gateway verifies) |
| `PAYFLOW_API_KEY_PEPPER` | `<64 hex chars>` | HMAC pepper. Secret API keys are stored only as HMAC hashes |
| `PAYFLOW_DATA_KEY` | `<base64 of 32 bytes>` | AES-GCM key that encrypts webhook signing secrets at rest |
| `PAYFLOW_DEV_MODE` | `true` | returns `dev_verification_url` on register and enables the dev mailbox |
| `PAYFLOW_CHECKOUT_BASE_URL` | `http://localhost:3100` | base of the hosted checkout URL |
| `PAYMENT_EXPIRY_MINUTES` / `PENDING_RESOLVE_SECONDS` | `15` / `30` | unpaid payment expiry and when PENDING payments get resolved |
| `FRAUD_TIMEOUT_SECONDS` | `10` | how long payment-service waits for fraud-service before falling back to REVIEW |
| `ADMIN_BOOTSTRAP_EMAIL` / `_PASSWORD` | `admin@payflow.local` / `Admin@12345` | first admin, created at startup if no admin exists (**local only**) |
| `PAYFLOW_DB_HOST` / `_PORT` / `_NAME` | `localhost` / `5432` / `payflow` | database location |
| `FRAUD_PROVIDER` | `mock` | `rules`, `mock`, `openai` or `azure_openai`. `mock` is deterministic and fully offline |
| `AI_TIMEOUT_SECONDS` | `5` | AI call timeout in fraud-service |
| `OPENAI_*`, `AZURE_OPENAI_*` | empty | only needed for a real AI provider (see 5.4) |

### 5.3 `galaxyhub\.env`

```powershell
$lines = @(
  "# GalaxyHub local environment - DO NOT COMMIT.",
  "GALAXYHUB_JWT_SECRET=$(New-HexSecret 48)",
  "PAYFLOW_API_BASE_URL=http://localhost:8100",
  "PAYFLOW_SECRET_KEY=",
  "PAYFLOW_WEBHOOK_SECRET=",
  "GALAXYHUB_PUBLIC_URL=http://localhost:3000"
)
[System.IO.File]::WriteAllLines("$env:STACK_ROOT\galaxyhub\.env", [string[]]$lines, (New-Object System.Text.UTF8Encoding($false)))
```

- `GALAXYHUB_JWT_SECRET` signs the shop's customer session cookie (`gh_session`).
- `PAYFLOW_SECRET_KEY` and `PAYFLOW_WEBHOOK_SECRET` stay **empty on purpose**. PayFlow issues them
  (section 7), the same way a real business gets keys from Stripe. Until they are filled in, checkout on
  GalaxyHub is disabled.

Check that the keys are present **without printing the values**:

```powershell
Get-Content $env:STACK_ROOT\payflow\.env   | ForEach-Object { ($_ -split '=', 2)[0] }
Get-Content $env:STACK_ROOT\galaxyhub\.env | ForEach-Object { ($_ -split '=', 2)[0] }
```

The web apps need no `.env`. payflow-web forwards `/api/*` to `http://localhost:8100` by default
(`PAYFLOW_GATEWAY_URL`). galaxyhub-web forwards to `http://localhost:8080` by default (`GALAXYHUB_API_URL`).

### 5.4 Optional: real AI for fraud (Azure OpenAI)

The default `FRAUD_PROVIDER=mock` needs no internet and no keys. To switch to Azure OpenAI:

1. Your instructor provides `.secrets\azure-openai.env` (in the master workspace it is `C:\Projects\july\.secrets\azure-openai.env`). It sits outside both repos and
   contains `AZURE_OPENAI_ENDPOINT`, `AZURE_OPENAI_API_KEY` and `AZURE_OPENAI_DEPLOYMENT`.
2. Copy those three values into the matching lines of `payflow\.env` in an editor. **Never print, paste or
   commit them.**
3. Set `FRAUD_PROVIDER=azure_openai`.
4. Restart **fraud-service** only.

The AI only receives synthetic, derived transaction features. It can only **raise** risk, never lower it.

---

## 6. Build and start each service by hand

Open **one PowerShell window per component**, so you can watch each log. Start them **in this order** and
wait for each health check to pass before starting the next. This is the same order `start-all.ps1` uses.

**Why this order:** payment-service calls merchant, ledger, fraud and analytics. The gateway forwards to all
of them. The web apps call the gateway or galaxyhub-api. Starting dependencies first avoids failed first requests.

Health checks: each "Verify" line below is a plain command that works in any spare PowerShell window. `200`
means the service is up. An error such as "Unable to connect" means it is not up yet (or failed: check its window).

### 6.0 One-time builds and installs

**PayFlow Java services** (one Maven reactor build produces 4 runnable jars plus a shared library):

```powershell
cd $env:STACK_ROOT\payflow
mvn -B -f services\pom.xml package -DskipTests
```

The first build downloads dependencies and takes a few minutes. It produces
`services\<service>\target\<service>-1.0.0-SNAPSHOT.jar` for `gateway`, `merchant-service`,
`payment-service` and `ledger-service`.

**PayFlow Python services** (one virtual environment each):

```powershell
cd $env:STACK_ROOT\payflow\fraud-service
py -3.12 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements-dev.txt

cd $env:STACK_ROOT\payflow\analytics-service
py -3.12 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements-dev.txt
```

`requirements-dev.txt` includes `requirements.txt` plus pytest and respx, which you need in section 10.
Calling `.venv\Scripts\python.exe` directly means you never need to run `Activate.ps1`, so the execution
policy does not get in the way.

**PayFlow web:**

```powershell
cd $env:STACK_ROOT\payflow\web
npm install --no-audit --no-fund
```

**GalaxyHub API and web:**

```powershell
cd $env:STACK_ROOT\galaxyhub
mvn -B -f api\pom.xml package -DskipTests        # -> api\target\galaxyhub-api-0.1.0-SNAPSHOT.jar
cd $env:STACK_ROOT\galaxyhub\web
npm install --no-audit --no-fund
```

### 6.1 Window 1: merchant-service (8101)

```powershell
cd $env:STACK_ROOT\payflow\services\merchant-service
java -Xms64m -Xmx384m -jar target\merchant-service-1.0.0-SNAPSHOT.jar
```

Verify (expect `200`): `(Invoke-WebRequest http://127.0.0.1:8101/actuator/health -UseBasicParsing).StatusCode`

On first start, Flyway creates the `merchant` tables and the admin user is bootstrapped from `ADMIN_BOOTSTRAP_*`.

**Why start in the module folder:** the service looks for `.env` at `../../.env`, which is `payflow\.env`.
`-Xmx384m` caps each JVM's memory, because nine processes share your RAM.

### 6.2 Window 2: ledger-service (8103)

```powershell
cd $env:STACK_ROOT\payflow\services\ledger-service
java -Xms64m -Xmx384m -jar target\ledger-service-1.0.0-SNAPSHOT.jar
```

Verify: `(Invoke-WebRequest http://127.0.0.1:8103/actuator/health -UseBasicParsing).StatusCode`

### 6.3 Window 3: fraud-service (8105)

```powershell
cd $env:STACK_ROOT\payflow\fraud-service
.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8105
```

Verify: `(Invoke-WebRequest http://127.0.0.1:8105/health -UseBasicParsing).StatusCode`. The log shows `alembic upgrade head done` and
`fraud-service started provider=mock`.

### 6.4 Window 4: analytics-service (8104)

```powershell
cd $env:STACK_ROOT\payflow\analytics-service
.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8104
```

Verify: `(Invoke-WebRequest http://127.0.0.1:8104/health -UseBasicParsing).StatusCode`

**Why `--host 127.0.0.1`:** services listen only on the loopback interface, so nothing else on your
network can reach them. The only way in is through the gateway or the web apps.

### 6.5 Window 5: payment-service (8102)

```powershell
cd $env:STACK_ROOT\payflow\services\payment-service
java -Xms64m -Xmx384m -jar target\payment-service-1.0.0-SNAPSHOT.jar
```

Verify: `(Invoke-WebRequest http://127.0.0.1:8102/actuator/health -UseBasicParsing).StatusCode`

### 6.6 Window 6: payflow-gateway (8100)

```powershell
cd $env:STACK_ROOT\payflow\services\gateway
java -Xms64m -Xmx384m -jar target\gateway-1.0.0-SNAPSHOT.jar
```

Verify: `(Invoke-WebRequest http://127.0.0.1:8100/actuator/health -UseBasicParsing).StatusCode`

### 6.7 Window 7: payflow-web (3100)

```powershell
cd $env:STACK_ROOT\payflow\web
npm run dev
```

`npm run dev` runs `next dev -p 3100`. Verify by opening http://localhost:3100 (the first page load compiles
and can take a few seconds).

### 6.8 Window 8: galaxyhub-api (8080)

```powershell
cd $env:STACK_ROOT\galaxyhub\api
java -Xms64m -Xmx384m -jar target\galaxyhub-api-0.1.0-SNAPSHOT.jar
```

Verify: `(Invoke-WebRequest http://127.0.0.1:8080/actuator/health -UseBasicParsing).StatusCode`. Flyway creates the `shop` tables and the phone
catalogue is loaded. GalaxyHub reads `..\.env`, which is `galaxyhub\.env`.

### 6.9 Window 9: galaxyhub-web (3000)

```powershell
cd $env:STACK_ROOT\galaxyhub\web
npm run dev
```

`npm run dev` runs `next dev -p 3000`. Open http://localhost:3000. You can browse phones now, but checkout only
works after section 7.

### 6.10 Check all ports at once

```powershell
foreach ($p in 3000, 3100, 8080, 8100, 8101, 8102, 8103, 8104, 8105) {
  $l = Get-NetTCPConnection -State Listen -LocalPort $p -ErrorAction SilentlyContinue
  "{0,-5} {1}" -f $p, $(if ($l) { "LISTENING (pid $($l[0].OwningProcess))" } else { "-" })
}
```

---

## 7. Onboard GalaxyHub as a PayFlow merchant (seed the demo)

`payflow\scripts\seed-demo.ps1` does what a real business does in the PayFlow dashboard. It uses only the
**public APIs through the gateway (8100)**. Do it once, with PayFlow running (windows 1 to 7). You can use
option A (API calls) or option B (web UI).

The demo merchant account is `merchant@galaxyhub.local` / `Merchant@12345` (local demo only).

### Option A: Invoke-RestMethod, step by step

> **Run steps 1 to 6 in ONE PowerShell window.** They share variables (`$jwt`, `$key`, `$hook`). A new window
> starts empty, and step 6 would then write **blank** secrets into `galaxyhub\.env`. The secret key and webhook
> secret are shown only once, so if that happens: delete the old webhook endpoint, create a new key and a new
> webhook, and revoke the old key (steps 3 to 6 again, in one window).

```powershell
$gw = "http://localhost:8100"
$email = "merchant@galaxyhub.local"; $password = "Merchant@12345"
function PF($method, $path, $body = $null, $token = "") {
  $h = @{ Accept = "application/json" }; if ($token) { $h.Authorization = "Bearer $token" }
  $req = @{ Method = $method; Uri = "$gw$path"; Headers = $h; ContentType = "application/json" }
  if ($null -ne $body) { $req.Body = ($body | ConvertTo-Json -Depth 6) }
  Invoke-RestMethod @req
}
```

**1. Register the merchant.** The status becomes `PENDING_VERIFICATION`. In dev mode the response includes a
verification link.

```powershell
$reg = PF POST "/api/v1/auth/register" @{
  business_name = "GalaxyHub"; business_type = "E-commerce"; owner_name = "GalaxyHub Admin"
  email = $email; mobile = "9876543210"; website = "http://localhost:3000"; country = "IN"
  default_currency = "INR"; password = $password }
$reg.merchant_id; $reg.status
```

If you get HTTP 409, the merchant already exists. Skip to step 3.

**2. Verify the e-mail.** This is simulated: the "e-mail" is the `dev_verification_url`, which is also in the
dev mailbox at `GET /api/v1/auth/dev-mailbox?email=...`. The merchant then becomes `ACTIVE`.

```powershell
$token = [uri]::UnescapeDataString(([regex]::Match($reg.dev_verification_url, "token=([^&]+)")).Groups[1].Value)
(PF POST "/api/v1/auth/verify-email" @{ token = $token }).status      # ACTIVE
```

**3. Log in.** You get a JWT. Check that the merchant is active and that `http://localhost:3000` is an allowed
redirect origin. The `website` you registered with is added automatically.

```powershell
$jwt = (PF POST "/api/v1/auth/login" @{ email = $email; password = $password }).access_token
$me = PF GET "/api/v1/merchants/me" $null $jwt
$me.status; $me.allowed_redirect_origins
# Only if http://localhost:3000 is missing:
# PF PATCH "/api/v1/merchants/me" @{ allowed_redirect_origins = @($me.allowed_redirect_origins + "http://localhost:3000") } $jwt
```

**Why allowed origins:** PayFlow only redirects customers back to origins that the merchant registered. This
stops attackers from using checkout as an open redirect.

**4. Create a secret API key.** The full `sk_test_...` value is returned **only in this response**. Keep it in
a variable and do not echo it.

```powershell
$key = PF POST "/api/v1/api-keys" @{ type = "SECRET" } $jwt
"created key ending in " + $key.secret.Substring($key.secret.Length - 4)
```

The script also revokes older ACTIVE secret keys (key rotation) with
`POST /api/v1/api-keys/{key_id}/revoke`. On a first run there are none.

**5. Register the webhook endpoint.** The `whsec_...` signing secret is also shown only once.

```powershell
$hook = PF POST "/api/v1/webhook-endpoints" @{ url = "http://localhost:8080/api/webhooks/payflow" } $jwt
```

**6. Write both secrets into `galaxyhub\.env`.** This replaces the empty lines.

```powershell
if (-not $key.secret -or -not $hook.signing_secret) { throw "key or webhook secret missing - run steps 3 to 5 in this window first. Nothing was written." }
$envPath = "$env:STACK_ROOT\galaxyhub\.env"
if (-not $env:STACK_ROOT -or -not (Test-Path $envPath)) { throw "galaxyhub\.env not found - is STACK_ROOT set in this window? (see step 3). Nothing was written." }
$lines = Get-Content $envPath | ForEach-Object {
  if     ($_ -match '^PAYFLOW_SECRET_KEY=')     { "PAYFLOW_SECRET_KEY=$($key.secret)" }
  elseif ($_ -match '^PAYFLOW_WEBHOOK_SECRET=') { "PAYFLOW_WEBHOOK_SECRET=$($hook.signing_secret)" }
  else { $_ } }
[System.IO.File]::WriteAllLines($envPath, [string[]]$lines, (New-Object System.Text.UTF8Encoding($false)))
Remove-Variable key, hook     # don't leave secrets in the session
```

### Option B: the PayFlow web UI

1. Open http://localhost:3100/register and register GalaxyHub. Use the same values as above, with the website
   `http://localhost:3000`.
2. Dev mode shows a verification link. Open it to activate the merchant.
3. Log in at http://localhost:3100/login. Under **Settings**, check that `http://localhost:3000` is an allowed
   redirect origin.
4. Under **Developers**, create a secret key, and add the webhook endpoint
   `http://localhost:8080/api/webhooks/payflow`. Copy each secret straight into `galaxyhub\.env` in an editor.
   They are shown only once.

### Restart galaxyhub-api (required)

Spring reads `.env` **only at startup**. In window 8, press **Ctrl+C**, then run the same `java -jar ...`
command again. galaxyhub-web does not need a restart.

What must restart after a `.env` change:

| Changed file / key | Restart |
|---|---|
| `galaxyhub\.env` (any key) | galaxyhub-api |
| `payflow\.env` `FRAUD_PROVIDER` / `AI_*` / `OPENAI_*` / `AZURE_OPENAI_*` | fraud-service |
| `payflow\.env` shared secrets (`PAYFLOW_INTERNAL_TOKEN`, `PAYFLOW_JWT_SECRET`, ...) | **all** PayFlow services. Existing API keys, webhook secrets and logins may stop working, so re-seed (section 7) |

---

## 8. End-to-end smoke test

1. Open **http://localhost:3000** and **register** a customer account (any name, e-mail, a mobile number
   with 10 or more digits, and a password).
2. Open a phone, for example http://localhost:3000/phones/galaxy-s26, pick a colour and storage size, and
   click **Add to cart**.
3. Go to the cart, then to **Checkout**. Fill in the address (name, mobile, address, city, state, PIN) and
   click **Pay with PayFlow**. You are taken to `http://localhost:3100/checkout/cs_test_...`. This is
   PayFlow's hosted checkout, with GalaxyHub's name, order and amount.
4. Pay with one of these test values:
   - **UPI** tab: `success@payflow`
   - **Card** tab: `4242424242424242`, any future expiry (for example `12 / 30`) and any CVC (for example `123`)
5. You see **"Payment successful"**, then *"Returning to GalaxyHub in 3s…"*, and you are **redirected
   automatically** to `http://localhost:3000/orders/<GH-ORD-...>/result`. The page shows **"Order confirmed"**.
   The shop asks PayFlow for the real status. It does not trust the redirect URL.

More test values to try:

| Method | Value | Outcome |
|---|---|---|
| UPI | `failure@payflow` | payment fails, and the shop offers Retry |
| UPI | `pending@payflow` | PENDING, resolved to success after about `PENDING_RESOLVE_SECONDS` |
| UPI | `timeout@payflow` | PENDING, resolved to failed (processor timeout) |
| Card | `4000000000000002` | declined |
| Card | any other number | rejected: "Use a PayFlow test card" (no real card data is accepted) |

6. **PayFlow admin** (local only): log in at http://localhost:3100/login with `admin@payflow.local` /
   `Admin@12345`. You land in `/admin`, which has an overview, merchants, payments, fraud review, ledger and
   audit logs.
7. **Merchant dashboard:** log out, then log in with `merchant@galaxyhub.local` / `Merchant@12345`. You land in
   `/dashboard`, where you can see the payment you just made, transactions, balance and ledger, and
   developer keys.

A fraud demo, based on the contract rules: an order above ₹2,00,000 adds +40 to the risk score. A score of 40
or more leads to **REVIEW**, which holds the funds until an admin approves the payment in the fraud review
queue. A single payment above ₹5,00,000 is a hard **BLOCK**. Note that the shop allows at most 5 units per
SKU per order.

---

## 9. Stopping everything by hand

- In each service window press **Ctrl+C**, then close the window. Stopping in reverse start order is
  tidiest, but any order works.
- If a window is gone but its port is still busy, free the ports:

```powershell
# Which process holds a port?
Get-NetTCPConnection -State Listen -LocalPort 8100 | Select-Object LocalPort, OwningProcess
Get-Process -Id (Get-NetTCPConnection -State Listen -LocalPort 8100).OwningProcess

# Stop whatever listens on the stack's ports. Only do this if nothing else of yours uses these ports.
foreach ($port in 3000, 3100, 8080, 8100, 8101, 8102, 8103, 8104, 8105) {
  Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue |
    ForEach-Object { Stop-Process -Id $_.OwningProcess -Force; "stopped pid $($_.OwningProcess) on port $port" }
}
```

PostgreSQL is a Windows service and keeps running. That is normal.

---

## 10. Running the tests by hand

These are the same commands `test-all.ps1` runs. The tests use the `payflow_test` and `galaxyhub_test`
databases and set their own properties, so they **never read `.env` secrets** and never touch your demo data.
PostgreSQL must be running, and section 4 must be done.

### PayFlow

```powershell
# Java: unit + integration tests for gateway, merchant, payment and ledger (DB payflow_test)
cd $env:STACK_ROOT\payflow\services
mvn -B -q verify

# Python: pytest (DB payflow_test)
cd $env:STACK_ROOT\payflow\fraud-service
.\.venv\Scripts\python.exe -m pytest -q
cd $env:STACK_ROOT\payflow\analytics-service
.\.venv\Scripts\python.exe -m pytest -q

# Web: lint + Vitest
cd $env:STACK_ROOT\payflow\web
npm run lint
npm test
```

### GalaxyHub

```powershell
# API: unit + integration tests (DB galaxyhub_test, PayFlow is stubbed in-process)
cd $env:STACK_ROOT\galaxyhub\api
mvn -B -q verify

# Web: lint + Vitest
cd $env:STACK_ROOT\galaxyhub\web
npm run lint
npm test
```

### End-to-end browser tests (Playwright, across both companies)

These need **the whole stack running** (section 6) and **the seeding done** (section 7).

```powershell
cd $env:STACK_ROOT\galaxyhub\e2e
npm install --no-audit --no-fund
npx playwright install chromium        # first time only: downloads the browser
npx playwright test
npx playwright show-report             # optional: HTML report
```

There are 6 tests: a successful UPI purchase with auto-redirect, a declined card followed by retry, a rejected
non-test card, the merchant portal, a check that a merchant is blocked from admin, and the admin portal.
`-q` only makes Maven quieter. Drop it to see the full output.

---

## 11. Troubleshooting

| Symptom | Likely cause | Fix |
|---|---|---|
| `psql : The term 'psql' is not recognized` | PostgreSQL `bin` is not on PATH | Do 2.3 again, then open a **new** terminal. Or call `& "C:\Program Files\PostgreSQL\17\bin\psql.exe"` |
| `password authentication failed for user "postgres"` | a different superuser password was set during install | use your real password in `$env:PGPASSWORD`, or reinstall PostgreSQL with `--superpassword postgres` |
| `password authentication failed for user "pf_merchant"` (or another `pf_*` / `gh_app` role) | roles not created, or the password differs from `<role>_dev` | run 4.2 / 4.4 again. They reset the passwords |
| `permission denied for schema ...` / `database "payflow" does not exist` | section 4.3 / 4.4 was skipped or only partly run | run it again. For a clean start, use 4.7 |
| Flyway error: `Validate failed` / `checksum mismatch` / `Detected failed migration` | a migration file changed after it was applied, or an earlier start failed halfway | local demo: reset the databases (4.7, then 4.3 and 4.4) and start again |
| Hibernate `Schema-validation: missing table` | Flyway did not run into the right schema | check the service's role and search_path (4.5). Reset if unsure |
| `Web server failed to start. Port 8101 was already in use` (or uvicorn/Next.js "address already in use") | an old process still holds the port | section 9: find and stop the owner of the port |
| Service starts, then all calls get `401 unauthorized` | `PAYFLOW_INTERNAL_TOKEN` is missing or different between services, or `.env` has a BOM | rewrite `.env` as UTF-8 without BOM (section 5). Restart **all** PayFlow services |
| Portal login does not work, JWT-related errors in the merchant-service or gateway log | `PAYFLOW_JWT_SECRET` missing from `payflow\.env` (it must be at least 32 chars) | check the key names (5.3 check command), add it with `New-HexSecret 48`, restart merchant-service and the gateway |
| GalaxyHub checkout is disabled, or PayFlow returns 401 | `PAYFLOW_SECRET_KEY` is empty or revoked, or galaxyhub-api was not restarted | redo section 7, then restart galaxyhub-api |
| Payment succeeds but the order stays "pending" | webhook secret mismatch, or galaxyhub-api is down | check `PAYFLOW_WEBHOOK_SECRET`. The shop's reconciler also syncs pending orders every 30 s |
| "Pay with PayFlow" fails with a validation error from PayFlow | `http://localhost:3000` is not in the merchant's allowed redirect origins (PayFlow checks `return_url` / `cancel_url`) | section 7, step 3 (or Settings in the dashboard) |
| `running scripts is disabled on this system` | PowerShell execution policy | `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned`. The manual steps avoid scripts by calling `.venv\Scripts\python.exe` directly |
| `py -3.12` not found | Python 3.12 is not installed, or the launcher is missing | `winget install -e --id Python.Python.3.12`, then open a new terminal |
| `mvn` uses the wrong Java | `JAVA_HOME` points to another JDK | set `JAVA_HOME` to Temurin 21 and open a new terminal. Check with `mvn -v` |
| npm `ENAMETOOLONG` / path errors | long Windows paths | keep the workspace on a short path without spaces (such as `C:\Projects\july-test`) and run `git config --global core.longpaths true` |
| Every payment goes to REVIEW with reason `FRAUD_SERVICE_UNAVAILABLE` | fraud-service is down (fail-safe: funds are held) | start fraud-service (6.3). This is the intended safety behaviour |

---

## 12. The script method (short version)

Once you understand the manual steps, the scripts do the same work in a few commands. If PowerShell blocks
them, run once: `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned`.

```powershell
# 1. Databases (roles, DBs, schemas, grants). Add -Reset to drop and recreate everything.
cd $env:STACK_ROOT\payflow;   .\database\setup-database.ps1 -PostgresPassword postgres
cd $env:STACK_ROOT\galaxyhub; .\database\setup-database.ps1 -PostgresPassword postgres

# 2. .env files with fresh random secrets (FRAUD_PROVIDER=mock). Does nothing if .env already exists.
cd $env:STACK_ROOT\payflow;   .\scripts\init-env.ps1
cd $env:STACK_ROOT\galaxyhub; .\scripts\init-env.ps1

# 3. Start PayFlow (builds jars, venvs and node_modules if missing; one window per component)
cd $env:STACK_ROOT\payflow;   .\scripts\start-all.ps1

# 4. Onboard GalaxyHub as a merchant -> writes PAYFLOW_SECRET_KEY / PAYFLOW_WEBHOOK_SECRET into galaxyhub\.env
cd $env:STACK_ROOT\payflow;   .\scripts\seed-demo.ps1

# 5. Start GalaxyHub (if galaxyhub-api was already running, stop and start it again so it reads the new key)
cd $env:STACK_ROOT\galaxyhub; .\scripts\start-all.ps1

# Stop (each repo). -ByPort also frees anything still listening on that repo's ports.
.\scripts\stop-all.ps1
.\scripts\stop-all.ps1 -ByPort

# Tests
cd $env:STACK_ROOT\payflow;   .\scripts\test-all.ps1           # mvn verify + pytest + web lint/vitest
cd $env:STACK_ROOT\galaxyhub; .\scripts\test-all.ps1 -E2E      # api + web, plus Playwright (stack running + seeded)
```

Useful switches: `start-all.ps1 -Rebuild` (forces `mvn package`), `-Background` (hidden windows, logs in
`<repo>\logs\`), `-SkipWeb`. PayFlow only: `-Only gateway,payment-service`.

> **Warning:** `init-env.ps1 -Force` **regenerates every secret** in that repo's `.env`.
> - In PayFlow, existing logins, API keys and encrypted webhook secrets stop working, so you must re-run
>   `seed-demo.ps1` and restart everything.
> - In GalaxyHub, `-Force` empties `PAYFLOW_SECRET_KEY` and `PAYFLOW_WEBHOOK_SECRET`.
>
> Only use `-Force` when you really mean to start over.
