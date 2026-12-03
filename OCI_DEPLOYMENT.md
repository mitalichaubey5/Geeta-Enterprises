# Geeta Enterprises — Phase 2D OCI Always Free Deployment Preparation

Status: **PREPARED ONLY — NOT DEPLOYED**. No OCI account, instance, bucket, load balancer, API, billing change, Firebase deployment, or production data change was created or modified.

This document describes a zero-mandatory-monthly-cost deployment path using:

- **OCI Ampere A1 Always Free** ARM64 Ubuntu VM for Docker + Nginx + the Spring Boot API.
- **Existing Firebase Authentication and Cloud Firestore** unchanged.
- **Firebase Hosting** for static frontend files only. Firebase Hosting does **not** proxy `/api` to OCI.
- **Explicit HTTPS OCI API base** injected into the frontend before modules load, with matching CORS on the backend.
- No database migration, no Cloud Run requirement, no paid managed database, no paid load balancer.

## Files prepared in Phase 2D

| File | Purpose |
| --- | --- |
| `backend/Dockerfile` | Added `curl` to the runtime stage so Compose health checks work without external tooling. |
| `public/js/config.js` | Local HTTP still uses `http://localhost:8080/api`. Production requires explicit `window.GEETA_CONFIG.apiBase`; relative `/api` is supported only when explicitly set. |
| `public/js/config.production.example.js` | Template showing the explicit HTTPS OCI API URL required with Firebase Hosting. |
| `deploy/oci/docker-compose.yml` | Backend container, non-root runtime, ARM64 platform, restart policy, health check, read-only filesystem, secret injection. |
| `deploy/oci/.env.example` | Non-secret environment variable template. |
| `deploy/oci/nginx/geeta-api.conf` | HTTPS reverse-proxy template for the API domain. |
| `deploy/oci/systemd/geeta.service` | Optional boot/recovery unit for the Compose stack. |
| `.gitignore` | Excludes `deploy/oci/secrets/`, `deploy/oci/.env`, `dist-firebase/`, and `public/js/config.production.js`. |
| `README.md` | Documentation index updated. |
| `OCI_DEPLOYMENT.md` | This guide. |

No existing feature, route, billing calculation, GST rule, stock rule, owner check, or Firestore rule was removed or weakened.

## Verified locally vs assumptions

**Verified locally in this checkout — not proof of production readiness:**

- Maven `clean verify`: 34 tests passed, 0 failures/errors.
- All 26 JavaScript files pass `node --check`; frontend billing regression passed.
- Docker Compose config renders successfully.
- JSON config files parse; 18 Firestore indexes, 0 field overrides.
- All 13 module-based HTML pages reach `public/js/config.js` through their module imports. `404.html` is a static fallback with no API calls.
- A dry run of the Hosting injection produced a `dist-firebase` copy where all 13 module HTML pages contain `window.GEETA_CONFIG`.
- No service-account JSON, private key, or secret-pattern hit was found in tracked files or Phase 2D additions.
- Active `firebase.json`, `firestore.rules`, and `firestore.indexes.json` are unchanged.

**Assumptions requiring live verification — not locally proven:**

- OCI Always Free shape limits, region capacity, and free transfer/storage allowances.
- Firebase Spark quota values and that current usage fits them.
- Ubuntu ARM64 package names and command behavior for Docker, Nginx, UFW, and Certbot.
- Multi-architecture support of the pinned `eclipse-temurin` tags; the image was not built locally because the Docker daemon is unavailable.
- `gcloud` availability, authentication, and IAM permissions on the operator's local machine.
- Let's Encrypt issuance for the real API domain and DNS propagation.

---

## 1. OCI account and Always Free instance setup

1. Sign in to Oracle Cloud. Complete whatever identity and payment-method verification OCI requires for your account. **Do not add funds or enable paid upgrades.**
2. Choose a home region with available **Ampere A1** capacity. Capacity is not guaranteed and frequently varies by region and Availability Domain.
3. Create a VM with these **Always Free** settings only:
   - Shape: `VM.Standard.A1.Flex`
   - OCPUs: up to `4` (the total free Ampere allocation)
   - Memory: up to `24 GB`
   - Image: Ubuntu 22.04 or 24.04 **ARM64**
   - Boot volume: keep within the free block-volume allowance; do not add large extra volumes.
   - Networking: create the VM in a public subnet with an IPv4 address.
   - SSH: upload your public SSH key. Never use a password-only login.
4. In the VCN security list / network security group, allow inbound:
   - `22` from `<YOUR_ADMIN_IP>/32` only.
   - `80` from `0.0.0.0/0` and `::/0` for ACME HTTP-01.
   - `443` from `0.0.0.0/0` and `::/0`.
   - **Never** open `8080`. The backend container binds only to `127.0.0.1:8080`.
5. Disable password SSH authentication and keep only public-key authentication. If SSH must come from a changing IP, use OCI Bastion or VPN; do not allow `22` from `0.0.0.0/0`.
6. If OCI reports “out of capacity”, try another Availability Domain or region, or retry later. This is an OCI capacity issue, not an application issue.

**Do not select** AMD paid shapes, GPU shapes, paid flexible scaling above the free allocation, reserved public IPs if they are not free for your account, paid load balancers, or managed databases.

A paid load balancer is **not required to start**. Nginx on the OCI VM provides HTTPS termination and reverse proxying. A Cloud Storage backup bucket is also **not required to run the application**; Firestore is the live database. The optional backup procedure in section 9 is a separate, explicit decision and is not part of the minimum deployment.

## 2. ARM64 Ubuntu server preparation

```bash
ssh ubuntu@<OCI_PUBLIC_IP>
sudo apt-get update
sudo apt-get upgrade -y
sudo timedatectl set-timezone Asia/Kolkata
sudo hostnamectl set-hostname geeta-api

sudo apt-get install -y ufw git curl ca-certificates

# Replace <YOUR_ADMIN_IP> with the public IP you will SSH from.
sudo ufw allow from <YOUR_ADMIN_IP> to any port 22 proto tcp
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw --force enable
sudo ufw status verbose
```

Keep the instance clock synchronized; `systemd-timesyncd` is normally enabled by default. Check with `timedatectl status`.

Verify SSH hardening before continuing:

```bash
sudo sshd -T | grep -E '^(passwordauthentication|permitrootlogin|pubkeyauthentication) '
```

Expected: `passwordauthentication no`, `permitrootlogin no` or `prohibit-password`, `pubkeyauthentication yes`.

UFW default is deny-incoming/allow-outgoing. Do **not** run `sudo ufw allow 8080/tcp`; port `8080` must stay reachable only from the host itself. After applying UFW and the OCI security list, confirm from your local machine that `ssh ubuntu@<OCI_PUBLIC_IP>` still works before closing the session.

## 3. Docker installation

```bash
sudo apt-get install -y docker.io docker-compose-plugin
sudo systemctl enable --now docker
sudo usermod -aG docker ubuntu
newgrp docker

docker version
docker compose version
```

The Compose file sets `platform: linux/arm64` by default. That matches Ampere A1 and avoids accidental amd64 emulation.

## 4. Secure environment configuration

### 4.1 Get the code onto the instance

```bash
sudo mkdir -p /opt/geeta
sudo chown ubuntu:ubuntu /opt/geeta
cd /opt/geeta
git clone <YOUR_REPOSITORY_URL> app
cd app
```

If the repository is private, use a deploy key or HTTPS token with minimal scope. Never store a token in plain text on the instance.

### 4.2 Firebase Admin credential — never in Git or the image

Prerequisites for every `gcloud` command below: a local Google Cloud CLI installation, an authenticated operator via `gcloud auth login`, and sufficient project permissions such as Project Owner/Editor or the combined rights to create service accounts, bind project IAM, and manage service-account keys. The target project must already exist. These commands were **not executed** during this phase.

Run them on your **trusted local admin machine**, not on the OCI instance unless you deliberately install and authenticate the Google Cloud CLI there. Use a **dedicated Google service account** for the backend with only the data role it needs:

```bash
gcloud iam service-accounts create geeta-oci-runtime \
  --display-name="Geeta OCI runtime" \
  --project=geeta-enterprises-db551

gcloud projects add-iam-policy-binding geeta-enterprises-db551 \
  --member="serviceAccount:geeta-oci-runtime@geeta-enterprises-db551.iam.gserviceaccount.com" \
  --role="roles/datastore.user"
```

`roles/datastore.user` is sufficient for Firestore document reads/writes. Do **not** grant Owner, Editor, Datastore Admin, Firebase Admin, IAM Admin, or Cloud Storage roles to the runtime identity.

Verify the restriction before creating a key:

```bash
gcloud projects get-iam-policy geeta-enterprises-db551 \
  --flatten="bindings[].members" \
  --filter="bindings.members:serviceAccount:geeta-oci-runtime@geeta-enterprises-db551.iam.gserviceaccount.com" \
  --format="table(bindings.role)"
```

Expected output is only `roles/datastore.user`. If any other role appears, remove it before continuing.

Create and download the service-account JSON key only on your trusted local machine, then copy it directly to the OCI host:

```bash
gcloud iam service-accounts keys create ./geeta-oci-runtime-key.json \
  --iam-account=geeta-oci-runtime@geeta-enterprises-db551.iam.gserviceaccount.com \
  --project=geeta-enterprises-db551
chmod 600 ./geeta-oci-runtime-key.json

ssh ubuntu@<OCI_PUBLIC_IP> "mkdir -p /opt/geeta/secrets && chmod 700 /opt/geeta/secrets"
scp ./geeta-oci-runtime-key.json ubuntu@<OCI_PUBLIC_IP>:/opt/geeta/secrets/firebase-admin.json
ssh ubuntu@<OCI_PUBLIC_IP> "chmod 600 /opt/geeta/secrets/firebase-admin.json"
```

Delete the local downloaded key from unsecured locations after the copy. Never open, paste, or commit the JSON contents. Check key inventory with `gcloud iam service-accounts keys list --iam-account=geeta-oci-runtime@geeta-enterprises-db551.iam.gserviceaccount.com --project=geeta-enterprises-db551`; revoke unknown keys with `gcloud iam service-accounts keys delete <KEY_ID> --iam-account=geeta-oci-runtime@geeta-enterprises-db551.iam.gserviceaccount.com --project=geeta-enterprises-db551`.

The JSON key is a private credential. It is mounted as a read-only Docker secret at `/run/secrets/firebase_service_account.json` and is **never** copied into the Docker image or Git repository.

Path consistency check:

| Location | Value | Purpose |
| --- | --- | --- |
| OCI host | `/opt/geeta/secrets/firebase-admin.json` | Source file copied by `scp`; mode `600`, owned by `ubuntu`. |
| `/opt/geeta/.env` | `FIREBASE_CREDENTIALS_FILE=/opt/geeta/secrets/firebase-admin.json` | Tells Compose where the host file is. |
| Compose `secrets.firebase_service_account.file` | `${FIREBASE_CREDENTIALS_FILE:-/opt/geeta/secrets/firebase-admin.json}` | Default host path. |
| Container | `/run/secrets/firebase_service_account.json` | `GOOGLE_APPLICATION_CREDENTIALS` target; read-only, uid/gid `10001`, mode `0400`. |

The Docker daemon reads the host file as root and mounts it into the container with the uid/gid/mode declared in `deploy/oci/docker-compose.yml`.

### 4.3 Non-secret environment file

```bash
# /opt/geeta is owned by ubuntu; do not create a root-owned env file.
cp /opt/geeta/app/deploy/oci/.env.example /opt/geeta/.env
chmod 600 /opt/geeta/.env
nano /opt/geeta/.env
```

Set:

| Variable | Example | Notes |
| --- | --- | --- |
| `PORT` | `8080` | Container listens here. |
| `APP_TIMEZONE` | `Asia/Kolkata` | Shop timezone for reports and bills. |
| `APP_CORS_ALLOWED_ORIGINS` | `https://geeta-enterprises-db551.web.app` | Exact Firebase Hosting origin(s), comma-separated. No wildcard. Must match the frontend origin that calls the OCI API. |
| `FIREBASE_ADMIN_ENABLED` | `true` | Never disable in production. |
| `FIREBASE_PROJECT_ID` | `geeta-enterprises-db551` | Existing Firebase project. |
| `FIREBASE_CREDENTIALS_FILE` | `/opt/geeta/secrets/firebase-admin.json` | Host path to the JSON; not a secret value itself. |
| `DOCKER_PLATFORM` | `linux/arm64` | Keep on Ampere A1. |

### 4.4 Backend environment variables used by the application

The application reads exactly these values:

- `PORT` → `server.port`
- `APP_TIMEZONE` → `app.timezone`
- `APP_CORS_ALLOWED_ORIGINS` → `app.cors.allowed-origins`
- `FIREBASE_ADMIN_ENABLED` → `firebase.enabled`
- `FIREBASE_PROJECT_ID` → `firebase.project-id`
- `GOOGLE_APPLICATION_CREDENTIALS` → `firebase.credentials-path` (provided by the Docker secret)

No other backend environment variable is required.

## 5. Build and deploy the backend

Building directly on the ARM64 OCI instance avoids any registry and avoids amd64 emulation:

```bash
cd /opt/geeta/app/deploy/oci
docker compose --env-file /opt/geeta/.env build
docker compose --env-file /opt/geeta/.env up -d
docker compose ps
docker compose logs -f api
```

Local health check on the instance:

```bash
curl -fsS http://127.0.0.1:8080/api/health
```

Expected fields: `status=ok`, `service=geeta-enterprises-api`, `firebaseConfigured=true`, `projectId=geeta-enterprises-db551`.

If `firebaseConfigured=false`, check that the secret file exists, is readable by uid `10001`, and that `GOOGLE_APPLICATION_CREDENTIALS` points to `/run/secrets/firebase_service_account.json`.

The Compose stack uses:

- `restart: unless-stopped`
- non-root uid/gid `10001`
- read-only root filesystem with writable `/tmp`
- `no-new-privileges` and all Linux capabilities dropped
- log rotation (10 MB × 3 files)
- a health check on `/api/health`

API exposure check: the Compose port mapping is `127.0.0.1:8080:8080`. Port `8080` is not opened in UFW or the OCI security list. The only public entry to the API is HTTPS through Nginx on `443`; HTTP on `80` is used only for ACME challenge and redirect. Confirm with:

```bash
docker compose -f /opt/geeta/app/deploy/oci/docker-compose.yml ps
ss -lntp | grep ':8080'
sudo ufw status verbose
```

Expected: `8080` listens on `127.0.0.1` only; no UFW rule allows `8080`.

Optional systemd boot wrapper:

```bash
sudo cp /opt/geeta/app/deploy/oci/systemd/geeta.service /etc/systemd/system/geeta.service
sudo systemctl daemon-reload
sudo systemctl enable geeta.service
sudo systemctl start geeta.service
```

If you enable this unit, use it for start/stop operations instead of mixing manual `docker compose down` commands.

## 6. HTTPS and domain configuration

Point a DNS `A` record to the OCI public IP, for example `api.example.com → <OCI_PUBLIC_IP>`.

Install Nginx and Certbot:

```bash
sudo apt-get install -y nginx certbot python3-certbot-nginx
sudo mkdir -p /var/www/certbot
```

Create a temporary HTTP-only challenge config:

```bash
sudo tee /etc/nginx/sites-available/geeta-http >/dev/null <<'EOF'
server {
    listen 80;
    server_name api.example.com;
    location /.well-known/acme-challenge/ { root /var/www/certbot; }
    location / { return 404; }
}
EOF
sudo ln -sf /etc/nginx/sites-available/geeta-http /etc/nginx/sites-enabled/geeta-http
sudo nginx -t
sudo systemctl reload nginx
```

Obtain the certificate:

```bash
sudo certbot certonly --webroot -w /var/www/certbot \
  -d api.example.com \
  --agree-tos -m admin@example.com --no-eff-email
```

Install the full reverse-proxy config:

```bash
sudo rm /etc/nginx/sites-enabled/geeta-http
sudo cp /opt/geeta/app/deploy/oci/nginx/geeta-api.conf /etc/nginx/sites-available/geeta-api
sudo ln -s /etc/nginx/sites-available/geeta-api /etc/nginx/sites-enabled/geeta-api
sudo nginx -t
sudo systemctl reload nginx
```

Replace every `api.example.com` in the config with your real API domain. Certbot renewal is installed as a timer; test it with:

```bash
sudo certbot renew --dry-run
```

The Nginx config preserves the full `/api/...` path and exposes only HTTPS externally. The backend container binds to `127.0.0.1:8080`, not the public interface.

## 7. Firebase Hosting configuration

Keep the active `firebase.json` static-only. Do **not** copy the Cloud Run example into it for this OCI path. Firebase Hosting serves only HTML/CSS/JS; it does **not** proxy `/api` to OCI.

### Option A - Firebase Hosting frontend + OCI API (intended architecture)

1. Decide the exact values. Replace placeholders with real values at deployment time:

```text
API_BASE    = https://api.example.com/api
CORS_ORIGIN = https://geeta-enterprises-db551.web.app
```

If a custom Hosting domain is used, add it comma-separated to CORS. Use no wildcard and no `http://` value on an HTTPS page.

2. Set `APP_CORS_ALLOWED_ORIGINS` in `/opt/geeta/.env` on the OCI host to that exact origin, then restart the API:

```bash
nano /opt/geeta/.env
cd /opt/geeta/app/deploy/oci
docker compose --env-file /opt/geeta/.env up -d --force-recreate
```

CORS is backend configuration. Frontend source files are not edited for this step.

3. Inject the API base into a generated deployment copy on your local machine. Change only `$api` in this deploy-time script; do not edit source HTML, and do not commit the generated copy. `dist-firebase/` is gitignored:

```powershell
$api = "https://api.example.com/api"
$src = "public"
$out = "dist-firebase"

if (Test-Path $out) { Remove-Item $out -Recurse -Force }
Copy-Item $src $out -Recurse

Get-ChildItem $out -Filter *.html -Recurse | ForEach-Object {
    $html = Get-Content $_.FullName -Raw
    if ($html -notmatch 'window\.GEETA_CONFIG' -and $html.Contains('<script type="module"')) {
        $idx = $html.IndexOf('<script type="module"')
        $tag = "<script>window.GEETA_CONFIG = { apiBase: `"$api`" };</script>`r`n    "
        $html = $html.Insert($idx, $tag)
        Set-Content $_.FullName -Value $html -NoNewline
    }
}

# Expected: 13 module HTML pages. 404.html is a static fallback with no API calls.
Select-String -Path "$out\*.html" -Pattern 'window\.GEETA_CONFIG' |
    ForEach-Object { "$($_.Filename):$($_.LineNumber): $($_.Line.Trim())" }
```

`public/js/config.production.example.js` shows the same one-line pattern. All 13 module-based pages already import `public/js/config.js` through their module graph; injection only sets the global before those modules execute.

4. Deploy static files only when ready, from the generated copy:

```powershell
firebase deploy --project geeta-enterprises-db551 --only hosting --public dist-firebase
```

5. Browser verification must confirm requests go to `https://api.example.com/api/...`, not `localhost` and not `/api` on the Hosting origin.

### Option B - same-origin Nginx frontend + API (optional)

This is not the intended architecture. If you later serve `public/` from the same OCI Nginx origin as `/api`, the override must still be explicit because `config.js` does **not** default to `/api` on HTTPS:

```html
<script>window.GEETA_CONFIG = { apiBase: "/api" };</script>
```
## 8. Production verification checklist

Run these after deployment, without creating real business records unless explicitly approved:

```bash
curl -fsS https://api.example.com/api/health
docker compose -f /opt/geeta/app/deploy/oci/docker-compose.yml ps
docker compose -f /opt/geeta/app/deploy/oci/docker-compose.yml logs --tail=100 api
```

Verify:

1. `/api/health` returns `firebaseConfigured=true`.
2. Owner sign-in succeeds and `/api/auth/me` returns the active owner.
3. A non-owner account receives `403`; a missing token receives `401`.
4. The Network tab shows requests to `https://api.example.com/api/...` only; no `localhost` requests and no `/api` requests to the Hosting origin.
5. No CORS errors appear in the console.
6. Billing calculations, GST type/rate selection, quotations, customers, workers, attendance, reports, and notifications open normally.
7. Browser DevTools shows no direct Firestore business writes.
8. Firestore rules remain owner-only with all browser writes denied.
9. Reports return newest records and no composite-index warnings.
10. No real invoice, customer, or stock change is created during verification; use an isolated test product if needed.

## 9. Firestore backup and recovery

**Status: NOT CONFIGURED AND NOT TESTED.** No backup bucket, backup identity, schedule, or restore drill exists. Firestore is the persistent system of record, and no application data is stored only in the container filesystem.

**Safe strategy with no silent charges:** do not create any backup resource automatically. Keep the no-backup state explicit until you approve a bucket, confirm its region/free quota, set a lifecycle rule to expire old exports, and set a low billing alert. Then run a manual export only when needed and verify it. Until that procedure is completed and a restore is tested, there is **no guaranteed backup**.

A fully free automated Firestore backup **cannot be guaranteed**. Firebase automated/scheduled backups and Cloud Scheduler commonly require Blaze; a Cloud Storage bucket is separately metered. Do not assume either is free or included.

### Authoritative Google export/import (optional, requires explicit approval)

Use a **separate backup identity**, not the OCI runtime service account. It needs `roles/datastore.importExportAdmin` on the project and `roles/storage.objectAdmin` (or equivalent write/read/delete) on the existing backup bucket. Keep the runtime service account at only `roles/datastore.user`.

Billing note: a manual `gcloud firestore export` does not itself require a Firebase Blaze upgrade, but it requires a Cloud Storage bucket. Bucket storage, requests, and egress are separately metered and may incur charges outside free quotas, as stated above.

Manual export to an existing bucket:

```bash
gcloud firestore export \
  gs://<EXISTING_BACKUP_BUCKET>/geeta-backups/$(date +%F-%H%M) \
  --project=geeta-enterprises-db551
```

List/verify exports:

```bash
gcloud storage ls --recursive gs://<EXISTING_BACKUP_BUCKET>/geeta-backups/
```

Restore (destructive; never run against production without an approved maintenance window and a fresh export):

```bash
gcloud firestore import \
  gs://<EXISTING_BACKUP_BUCKET>/geeta-backups/<EXPORT_FOLDER> \
  --project=geeta-enterprises-db551
```

Important safeguards:

- The bucket must already exist or be created only after approval. Prefer a region compatible with Firestore `asia-south1`; confirm region-specific free quotas and pricing before creation.
- Estimate export size from current Firestore usage and apply lifecycle deletion so old exports do not exceed free storage. Do not assume backups are free.
- Test a full restore in a separate non-production Firebase project first. A production import can overwrite live documents and is not performed here.
- Import/export does not restore Firestore rules or indexes. Keep `firestore.rules` and `firestore.indexes.json` versioned in Git and deploy them separately only when approved.
- Never delete existing backups during routine maintenance.
- Do not grant `roles/datastore.importExportAdmin` or bucket write/delete roles to the OCI runtime identity; use the separate backup identity only for backup jobs.

### Local metadata backup

Keep copies of these outside the repository and outside the container:

- Firebase service-account JSON, encrypted.
- `/opt/geeta/.env`, encrypted.
- Nginx config and Let’s Encrypt account recovery information.
- Git remote credentials or deploy keys, encrypted.

## 10. Monitoring and free-tier cost safeguards

### OCI Always Free limits to verify in your own console

- Ampere A1: up to 4 OCPUs and 24 GB RAM free for eligible accounts.
- Block volume: free allowance is limited; keep total storage within it.
- Outbound data transfer: free allowance is limited, not unlimited.
- One public IPv4 address may be included; confirm before reserving additional addresses.
- Capacity and limits can change. Check the OCI Always Free page and your console before creating anything.

### Rules to avoid charges

- Use only `VM.Standard.A1.Flex`; never exceed the free OCPU/RAM allocation.
- Do not create a paid load balancer; Nginx on the VM is sufficient.
- Do not create a managed database; Firestore remains the database.
- Do not enable paid Google Cloud APIs for this path.
- Keep Firebase on Spark; details are in the next subsection. No billing plan is changed here.
- Create OCI Budget alarms and Firebase/Google billing alerts with low thresholds, even if you expect $0.
- Do not create a backup bucket unless you explicitly approve the optional backup procedure in section 9 and verify region/free quota first.
- Preserve configuration and any approved backups off-instance so a reclaimed or failed free VM does not mean total loss.

### Firebase Spark compatibility

No current application feature on this OCI path requires Blaze:

- Firebase Authentication: supported on Spark.
- Firebase Hosting static files: supported on Spark within quota.
- Firestore reads/writes from the OCI backend via Admin SDK: supported on Spark within quota.
- FCM, Remote Config, Crashlytics, and other paid/add-on services are not used by this architecture.

Blaze would be required only for the unused Phase 2C Cloud Run/Artifact Registry/Cloud Build path, or for scheduled/managed backups, Cloud Functions v2, or exceeding Spark quotas. This phase does **not** use those features and does **not** change billing.

Spark limits are approximately 20k writes/day, 50k reads/day, 1 GiB storage, and 10 GiB/month egress for Firestore, plus Hosting transfer/storage quotas. Confirm current values in the Firebase console. If the shop exceeds them, an upgrade decision is required from you; no automatic upgrade is performed here.

### Routine checks

```bash
docker compose -f /opt/geeta/app/deploy/oci/docker-compose.yml ps
docker stats --no-stream
df -h
free -h
sudo journalctl -u nginx --since "1 day ago" | tail -n 50
sudo certbot renew --dry-run
```

---

## API route coverage

All protected routes remain under `/api/**` and require a verified Firebase ID token plus active owner record. Public exceptions are `GET /api/health` and CORS `OPTIONS`.

Route groups: auth, dashboard, products/stock, customers, sales/invoices, quotations, workers/attendance, reports, notifications, settings. See `backend/README.md` for the complete endpoint table.

## Data-integrity review

- Sales, invoice creation, stock decrement, stock-history append, low-stock notification updates, invoice counter increment, and quotation conversion all occur inside one Firestore transaction in `SaleService`.
- Duplicate sale/invoice prevention uses a deterministic sale ID derived from owner UID + idempotency key; repeated requests return the existing record without changing stock.
- Cancellation is transactional, requires a reason, verifies owner, is idempotent via `stockRestored`, restores stock once, and appends a cancellation stock-history record.
- Quotation conversion rejects already-converted, cancelled, and rejected quotations and derives items/customer from the stored quotation.
- Manual stock adjustments and product quantity edits use transactions and write stock-history records.
- Owner authorization is enforced in `FirebaseTokenFilter` and `OwnerAuthorizationService`; repositories additionally filter by `ownerId`.

## Remaining blockers before real shop use

1. No OCI account, instance, DNS, TLS certificate, or Docker deployment has been created.
2. Firebase service-account key does not exist on any OCI host.
3. Firebase production rules/indexes are still not deployed.
4. The production API URL and CORS origin are placeholders; the frontend deployment copy has not been generated.
5. No live browser/UAT run has been performed against the OCI API.
6. Backup export/restore has not been configured or tested; the bucket and backup identity are undecided.
7. Firebase Web API key domain restrictions are not documented.
8. OCI Always Free capacity and current free-tier limits must be verified in the target account/region.
9. Nginx and systemd configs have not been syntax-checked on Ubuntu.
10. GST configuration and report output should be confirmed with the accountant before live invoicing.

## Exact next manual step

After you review and approve this preparation, the first manual action is **not** a deployment. It is to create the OCI Always Free `VM.Standard.A1.Flex` Ubuntu ARM64 instance in an available region, then return here and follow sections 2–5. Nothing in this repository should be deployed until the Firebase service-account key, API domain, CORS origins, and billing safeguards are confirmed.
