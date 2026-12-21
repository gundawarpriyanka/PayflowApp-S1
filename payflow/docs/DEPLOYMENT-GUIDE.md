# PayFlow – Deployment guide

## Stage I – local deployment (IMPLEMENTED)

Everything runs as local processes on Windows; the full walkthrough is in the [README](../README.md#6-installation--step-by-step).

| Order | Component | Command (from `payflow\`) | Health |
|---|---|---|---|
| 0 | PostgreSQL 17 | Windows service `postgresql-x64-17` | `Get-Service postgresql*` |
| 1 | databases & roles | `.\database\setup-database.ps1 -PostgresPassword postgres` | – |
| 2 | configuration | `.\scripts\init-env.ps1` | `payflow\.env` exists |
| 3 | all services | `.\scripts\start-all.ps1` (starts merchant → ledger → fraud → analytics → payment → gateway → web, waiting for each) | `/actuator/health`, `/health` |
| 4 | merchant onboarding | `.\scripts\seed-demo.ps1` | prints the merchant id |
| 5 | GalaxyHub | `..\galaxyhub\scripts\start-all.ps1` | http://localhost:3000 |

Start order matters only for a clean first start: payment-service tolerates missing collaborators
(fraud fail-safe, outbox retries) and catches up automatically when they come back.

Run a single component by hand (useful for debugging):

```powershell
cd C:\Projects\july\payflow\services\payment-service
java -jar target\payment-service-1.0.0-SNAPSHOT.jar          # reads ..\..\.env
cd C:\Projects\july\payflow\fraud-service
.\.venv\Scripts\python -m uvicorn app.main:app --host 127.0.0.1 --port 8105
cd C:\Projects\july\payflow\web
npm run dev                                                  # port 3100
```

## Stage II – containers, security scanning, Azure infrastructure (PLANNED – not implemented yet)

| Deliverable | Plan |
|---|---|
| Docker | multi-stage Dockerfile per component, non-root users, health checks, `.dockerignore`, Docker Compose with persistent PostgreSQL for local container testing |
| Security scanning | Gitleaks, SonarQube, OWASP Dependency-Check, Trivy, OWASP ZAP – with pipeline gates on critical findings |
| Terraform | reusable modules + `environments/dev`, `environments/prod`: resource group, VNet/subnets, AKS, ACR, Azure Database for PostgreSQL Flexible Server, Key Vault, Log Analytics, managed identities; remote state in Azure Storage |
| Azure DevOps CI | application pipelines (test → scan → build → Trivy → push to ACR) separate from infrastructure pipelines (fmt → validate → plan; apply with approval; never auto-destroy) |

Repository layout to be added: `infrastructure/docker`, `infrastructure/terraform/{modules,environments}`,
`infrastructure/azure-devops/pipelines`, `infrastructure/security`.

## Stage III – Kubernetes delivery and SRE (PLANNED – not implemented yet)

| Deliverable | Plan |
|---|---|
| Helm | one chart per component (Deployments, Services, ConfigMaps, Key Vault secret references, Ingress, HPA, requests/limits, readiness/liveness/startup probes) |
| Argo CD | GitOps repository, Application definitions per environment, automated sync where appropriate, health monitoring, rollback |
| Release strategies | rolling, blue/green, canary with traffic shifting and automatic rollback on failed health checks |
| SRE | OpenTelemetry tracing, Prometheus + Grafana (services already expose `/actuator/prometheus` and `/metrics`), Datadog, Dynatrace, Slack alerting, AIOps with OpenAI |

The Stage I code is already prepared for this: health endpoints, Prometheus metrics, request ids in every
log line, all configuration via environment variables, stateless services, and an outbox that can later
publish to Azure Service Bus.
