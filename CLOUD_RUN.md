# Cloud Run Deployment Preparation

Status: **prepared only**. No image was built or pushed, no API was enabled, no IAM binding was created, no Cloud Run service was deployed, and no Hosting/Firestore deployment was performed.

## Files prepared

- `backend/Dockerfile` — multi-stage Java 17 build + non-root JRE runtime.
- `backend/.dockerignore` — keeps credentials, local env files, build output, and backups out of the image context.
- `cloudrun/cloud-run-service.yaml` — Cloud Run service template with env vars, probes, resource limits, and runtime service account.
- `firebase.hosting.example.json` — inactive Hosting config preserving current settings and adding only the `/api/**` Cloud Run rewrite.
- `public/js/config.production.example.js` — same-origin `/api` or direct HTTPS backend URL.
- `firestore.rules.deployed-snapshot.txt` — historical Phase 1 rules snapshot only; it is expired test-mode rules and is **not** a safe rollback target.

## Runtime design

- Spring Boot reads `PORT`, `FIREBASE_ADMIN_ENABLED`, `FIREBASE_PROJECT_ID`, `APP_TIMEZONE`, and `APP_CORS_ALLOWED_ORIGINS` from the environment.
- `FIREBASE_ADMIN_ENABLED=true` and no `GOOGLE_APPLICATION_CREDENTIALS` means Firebase Admin uses Google Application Default Credentials (ADC) from Cloud Run.
- No service-account JSON is copied into the image or required at runtime.
- The public `/api/health` endpoint returns `status`, `service`, `timestamp`, `firebaseConfigured`, and `projectId`. It never returns credentials or secrets.
- Cloud Run startup and liveness probes call `/api/health`.
- The container runs as uid 10001 with a read-only-friendly JRE layout. No broad Owner/Editor role is used.

## Local build validation

Docker CLI is present (29.8.0) but the daemon is not running in this environment, so the container was **not built locally**. On a machine with a running Docker daemon:

```powershell
cd backend\
docker build --check -f Dockerfile .
docker build -t geeta-enterprises-api:local .
docker run --rm -p 8080:8080 -e FIREBASE_ADMIN_ENABLED=false geeta-enterprises-api:local
Invoke-RestMethod http://localhost:8080/api/health
```

`firebaseConfigured` will be `false` with `FIREBASE_ADMIN_ENABLED=false`; that is expected for a credential-free smoke test.

## Required Google Cloud services

The Firebase project `geeta-enterprises-db551` must be on the **Blaze** plan for Cloud Run, Artifact Registry, and Cloud Build. The Spark plan does not include Cloud Run.

| API | Purpose |
| --- | --- |
| `run.googleapis.com` | Cloud Run service |
| `artifactregistry.googleapis.com` | Container image storage |
| `cloudbuild.googleapis.com` | Build/push image from source |
| `firestore.googleapis.com` | Native-mode Firestore access |
| `iam.googleapis.com` | Service-account/IAM bindings |
| `cloudresourcemanager.googleapis.com` | Project-level IAM bindings |
| `logging.googleapis.com` | Cloud Run logs |

`gcloud` is not installed locally, so API enablement **could not be verified**. In Cloud Shell or another authenticated environment:

```bash
gcloud services list --enabled --project=geeta-enterprises-db551 --format="value(config.name)"
```

Do not enable the paid APIs until the cost note below is accepted.

## IAM plan

### Runtime service account

Create a dedicated identity; do not use the default compute service account.

```bash
gcloud iam service-accounts create geeta-api-runtime \
  --display-name="Geeta API runtime" \
  --project=geeta-enterprises-db551
```

Least-privilege Firestore data role:

```bash
gcloud projects add-iam-policy-binding geeta-enterprises-db551 \
  --member="serviceAccount:geeta-api-runtime@geeta-enterprises-db551.iam.gserviceaccount.com" \
  --role="roles/datastore.user"
```

`roles/datastore.user` grants document read/write access without admin, IAM, backup, or index-management permissions. Firebase ID-token verification uses Google's public keys and does not require a Firebase Admin IAM role.

### Deployment identity (separate from runtime)

The human/CI identity that deploys needs:

- `roles/run.admin` — deploy/manage the Cloud Run service.
- `roles/iam.serviceAccountUser` on the runtime service account — allow the service to use it.
- `roles/artifactregistry.writer` — push images.
- `roles/cloudbuild.builds.editor` — submit builds.

No `roles/owner`, `roles/editor`, `roles/datastore.admin`, or `roles/firebase.admin` is required for runtime.

### Hosting-to-Cloud Run access

Firebase Hosting invokes the service on behalf of end users. After deployment, allow public invocation while keeping application authorization in Firebase ID tokens:

```bash
gcloud run services add-iam-policy-binding geeta-enterprises-api \
  --region=asia-south1 \
  --project=geeta-enterprises-db551 \
  --member=allUsers \
  --role=roles/run.invoker
```

This is not broad data access; all protected endpoints still reject requests without a valid owner ID token.

## Expected costs

Published prices checked 21 Nov 2026. Mumbai (`asia-south1`) is Tier 1. Actual billing depends on the project's billing account and current pricing.

| Resource | Assumption | Expected cost |
| --- | --- | --- |
| Cloud Run | request-based billing, `min=0`, `max=2`, 1 vCPU, 512 MiB, low shop traffic | **$0/month** within free tier: 2M requests, 180k vCPU-s, 360k GiB-s |
| Cloud Run | if `min=1` keeps one instance warm all month | roughly **$8–10/month** after free tier, using idle CPU $0.0000025/vCPU-s and idle memory $0.0000025/GiB-s |
| Artifact Registry | one small Spring Boot image, <0.5 GiB | **$0/month** within free tier; above it ~$0.10/GiB-month |
| Cloud Build | occasional small Java builds | **$0/month** within 120 free minutes/day; then $0.003/minute |
| Firestore | Spark-style free quotas on Blaze: 1 GiB, 20k writes/day, 50k reads/day, 10 GiB egress/month | **$0/month** for this workload; beyond quotas: writes ~$0.06/100k, reads ~$0.03/100k, storage ~$0.18/GiB-month |
| Firebase Hosting | 10 GB storage, 360 MB/day transfer | **$0/month** for this workload |
| Cloud Logging | modest request logs | **$0/month** within free allowance; excess billed by GB ingested |

The prepared template uses `minScale: 0` and `maxScale: 2` to avoid idle always-on cost. No paid resource is created by this preparation. **Approval is required before enabling APIs or creating billable cloud resources.**

## Artifact Registry repository

Proposed repository: `geeta-enterprises` in `asia-south1`.

```bash
gcloud artifacts repositories create geeta-enterprises \
  --repository-format=docker \
  --location=asia-south1 \
  --description="Geeta Enterprises container images" \
  --project=geeta-enterprises-db551
```

## Build and deploy commands for the next stage (not run)

Replace the service template image tag if you want an immutable tag instead of `latest`.

```bash
gcloud builds submit \
  --tag asia-south1-docker.pkg.dev/geeta-enterprises-db551/geeta-enterprises/geeta-enterprises-api:latest \
  --project=geeta-enterprises-db551 \
  backend

gcloud run services replace cloudrun/cloud-run-service.yaml \
  --region=asia-south1 \
  --project=geeta-enterprises-db551

gcloud run services add-iam-policy-binding geeta-enterprises-api \
  --region=asia-south1 \
  --project=geeta-enterprises-db551 \
  --member=allUsers \
  --role=roles/run.invoker

gcloud run services describe geeta-enterprises-api \
  --region=asia-south1 \
  --project=geeta-enterprises-db551 \
  --format="value(status.url)"
```

Alternative single-command deploy if not using the YAML template:

```bash
gcloud run deploy geeta-enterprises-api \
  --image=asia-south1-docker.pkg.dev/geeta-enterprises-db551/geeta-enterprises/geeta-enterprises-api:latest \
  --region=asia-south1 \
  --project=geeta-enterprises-db551 \
  --service-account=geeta-api-runtime@geeta-enterprises-db551.iam.gserviceaccount.com \
  --platform=managed \
  --ingress=all \
  --allow-unauthenticated \
  --min=0 \
  --max=2 \
  --concurrency=80 \
  --timeout=60 \
  --cpu=1 \
  --memory=512Mi \
  --set-env-vars="PORT=8080,FIREBASE_ADMIN_ENABLED=true,FIREBASE_PROJECT_ID=geeta-enterprises-db551,APP_TIMEZONE=Asia/Kolkata,APP_CORS_ALLOWED_ORIGINS=https://<FIREBASE_HOSTING_ORIGIN>"
```

Before running either deploy command, replace `<FIREBASE_HOSTING_ORIGIN>` in `cloudrun/cloud-run-service.yaml` and in the `--set-env-vars` string with the real HTTPS Hosting origin (for example `https://geeta-enterprises-db551.web.app`). Never deploy the literal placeholder. With the `/api/**` rewrite, browser calls are same-origin, but the allow-list is still required for direct or preview-origin access.

## Firebase Hosting rewrite

Current `firebase.json` serves static files only. The inactive `firebase.hosting.example.json` preserves those exact settings and adds only:

```json
{
  "source": "/api/**",
  "run": {
    "serviceId": "geeta-enterprises-api",
    "region": "asia-south1"
  }
}
```

Do not copy it over `firebase.json` until the Cloud Run service exists. When ready:

```powershell
Copy-Item firebase.json firebase.json.before-cloudrun
Copy-Item firebase.hosting.example.json firebase.json
git diff -- firebase.json
```

Review the diff, then deploy Hosting separately. The frontend uses `/api` by default in the production example, so no invented backend hostname is required.

## Firestore preparation

- Local `firestore.rules` is owner-only with all browser writes denied.
- All 18 local composite indexes are owner-scoped.
- Deployed indexes were confirmed empty: `{"indexes":[],"fieldOverrides":[]}`.
- Deployed rules remain the stale, expired test-mode ruleset from Phase 1. `firestore.rules.deployed-snapshot.txt` records that rollback reference only. Do **not** restore those expired rules to reopen access; roll back only to a known-good owner-only ruleset captured before the new deployment.
- No rules or indexes were deployed in this phase.

Use the commands in `DEPLOYMENT.md` when approved.

## Remaining blockers

- `gcloud` is unavailable locally; APIs/IAM/service state cannot be checked here.
- Docker daemon is unavailable; local image build could not be executed.
- Firebase project must be confirmed on Blaze before Cloud Run/Artifact Registry/Cloud Build can be used.
- Real Hosting origin, final image digest, and Cloud Run URL are unknown until deployment.
- Firestore rules/indexes and Hosting are not deployed.
- Controlled UAT has not been run.
