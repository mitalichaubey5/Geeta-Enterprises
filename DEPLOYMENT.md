# Geeta Enterprises — Deployment Preparation

Status: **prepared only**. Nothing in this document has been deployed. No production Firestore data, rules, indexes, Hosting release, or backend service has been changed.

## Architecture

- Frontend: static HTML/CSS/vanilla JS served from `public/` by Firebase Hosting.
- Backend: Spring Boot REST API. All business reads/writes use the Firebase Admin SDK.
- Browser: Firebase Authentication only. It sends the ID token to the API; it does not write Firestore business collections.
- Firestore: owner-scoped reads in rules; **all browser writes are denied**. Backend Admin SDK is the only business writer.

## Local development

### Backend

Requirements: Java 17+, Maven wrapper, Firebase Admin credentials.

```powershell
$env:GOOGLE_APPLICATION_CREDENTIALS = "C:\secure\geeta-enterprises-db551-firebase-adminsdk-xxxxx.json"
$env:APP_CORS_ALLOWED_ORIGINS = "http://localhost:5500,http://127.0.0.1:5500,http://localhost:8080,http://127.0.0.1:8080"
cd backend
.\mvnw.cmd spring-boot:run
```

Health check:

```powershell
Invoke-RestMethod http://localhost:8080/api/health
```

`firebaseConfigured` must be `true` before protected endpoints work.

### Frontend

```powershell
npx http-server public -p 5500 -c-1
```

Open `http://localhost:5500/login.html`.

### Frontend API base

`public/js/config.js` defines `API_BASE` in exactly one place. Resolution order:

1. `window.GEETA_CONFIG.apiBase`
2. `window.GEETA_API_BASE` (legacy)
3. legacy `meta[name="geeta-api-base"]` (compat only; removed from all HTML pages)
4. `http://localhost:8080/api`

No HTML page contains a hardcoded localhost API URL. All API requests go through `public/js/api.js`; `auth.js` uses `api.me()` instead of a separate `fetch`.

### Tests

```powershell
cd backend
.\mvnw.cmd test
cd ..
$files = Get-ChildItem public\js -Filter *.js -Recurse -File
foreach ($file in $files) { node --check $file.FullName }
node tests/frontend/billing-calc.test.mjs
```

## Required environment variables

Backend variables are read from Spring property placeholders; environment variables use relaxed binding.

| Variable | Default | Purpose |
| --- | --- | --- |
| `PORT` | `8080` | HTTP port; Cloud Run injects its own `PORT` |
| `APP_TIMEZONE` | `Asia/Kolkata` | Shop date/report timezone |
| `APP_CORS_ALLOWED_ORIGINS` | localhost origins | Comma-separated frontend origins for CORS |
| `FIREBASE_ADMIN_ENABLED` | `true` | Set `false` only for credential-free tests |
| `FIREBASE_PROJECT_ID` | `geeta-enterprises-db551` | Firebase project |
| `GOOGLE_APPLICATION_CREDENTIALS` | empty | Absolute path to service-account JSON; never commit it |

See `backend/.env.example` for a non-secret template.

## Production API configuration

Do not invent a backend domain. With the planned Firebase Hosting `/api/**` rewrite, the frontend uses a same-origin path:

```html
<script>window.GEETA_CONFIG = { apiBase: "/api" };</script>
<script type="module" src="js/dashboard.js"></script>
```

If calling Cloud Run directly instead, set `apiBase` to the deployed HTTPS URL (`https://<BACKEND_HOST>/api`). `public/js/config.production.example.js` shows both forms and is **not loaded**. When an absolute HTTP API base is used on an HTTPS page, the browser logs a warning.

## CORS

Current config: `backend/src/main/java/com/geeta/enterprises/config/CorsConfig.java` reads `app.cors.allowed-origins`, backed by `APP_CORS_ALLOWED_ORIGINS` in `application.yml`.

- Local: localhost and 127.0.0.1 on ports 5500/8080 are allowed.
- Production: set `APP_CORS_ALLOWED_ORIGINS` to the exact HTTPS Hosting origin(s), separated by commas. Do not use `*`.
- Credentials are not used; the browser sends a Bearer token.
- If `/api/**` is routed through Firebase Hosting to Cloud Run, requests are same-origin and CORS is normally not exercised. Keep the allow-list configured for direct or preview-origin access.

## Firebase Hosting

Current `firebase.json` serves static files only; it has no `/api` rewrite.

Firebase Hosting **can** route `/api/**` to Cloud Run using a `run` rewrite. The full original path, including `/api`, is passed to the container, matching the Spring Boot controllers. See the inactive `firebase.hosting.example.json`:

```json
{
  "firestore": {
    "database": "(default)",
    "location": "asia-south1",
    "rules": "firestore.rules",
    "indexes": "firestore.indexes.json"
  },
  "hosting": {
    "public": "public",
    "ignore": ["firebase.json", "**/.*", "**/node_modules/**"],
    "rewrites": [
      {
        "source": "/api/**",
        "run": {
          "serviceId": "geeta-enterprises-api",
          "region": "asia-south1"
        }
      }
    ]
  }
}
```

`firebase.hosting.example.json` is inactive. It preserves the current `firebase.json` settings and adds only the `/api/**` rewrite; the original path is passed to Cloud Run. Do not copy it into `firebase.json` until the Cloud Run service exists.

## Proposed backend hosting

Cloud Run is the appropriate target because this is an HTTP Spring Boot API already integrated with Firebase/GCP, and there is no existing VM, container, or custom server configuration in the project. Firestore is in `asia-south1`; choose that region if available, otherwise the nearest supported region.

Phase 2C preparation added `backend/Dockerfile`, `backend/.dockerignore`, `cloudrun/cloud-run-service.yaml`, and `CLOUD_RUN.md`. The image has not been built or pushed, the service has not been deployed, and the Hosting rewrite is still inactive. See `CLOUD_RUN.md` for APIs, IAM, costs, and exact next-stage commands.

## Firestore rules and indexes

Local files:

- `firestore.rules`: owner-only reads; `allow write: if false` for every business collection.
- `firestore.indexes.json`: 18 composite indexes.

Index summary:

| Collection group | Count |
| --- | ---: |
| `products` | 3 |
| `customers` | 2 |
| `sales` | 3 |
| `invoices` | 1 |
| `quotations` | 2 |
| `workers` | 1 |
| `attendance` | 2 |
| `stockHistory` | 2 |
| `notifications` | 2 |
| **Total** | **18** |

Project: `geeta-enterprises-db551` (from `.firebaserc`). `firebase.json` targets database `(default)` in `asia-south1`.

Current deployed state read-only checks:

- `firebase firestore:indexes --project geeta-enterprises-db551 --json` → `{"indexes":[],"fieldOverrides":[]}`.
- Active ruleset from the Phase 1 inspection was the stale test-mode rule `request.time < timestamp.date(2026, 6, 21)` (expired 21 Jun 2026), ruleset `97e20ada-51f4-415d-bdb4-a1770b322dfe`. No deployment has occurred since, so it is unchanged.

## Exact Firebase commands prepared (not run)

Pre-checks:

```powershell
firebase projects:list --json
firebase firestore:indexes --project geeta-enterprises-db551 --json
```

Deploy rules only:

```powershell
firebase deploy --project geeta-enterprises-db551 --only firestore:rules
```

Deploy indexes only:

```powershell
firebase deploy --project geeta-enterprises-db551 --only firestore:indexes
```

Deploy both:

```powershell
firebase deploy --project geeta-enterprises-db551 --only firestore:rules,firestore:indexes
```

Hosting (later, after Cloud Run exists and the active config is updated):

```powershell
firebase deploy --project geeta-enterprises-db551 --only hosting
```

## Expected impact and rollback

- Rules deployment changes browser authorization immediately; it does not write business data. Browser writes become impossible; backend Admin SDK continues normally.
- Index deployment builds query indexes; it does not modify documents. Ordered report/list queries stop needing fallback reads.
- Rollback rules: save the currently deployed rules source from Firebase Console before deploying, then restore that saved source into `firestore.rules` and run the rules deploy command above. The expired Phase 1 test-mode snapshot in `firestore.rules.deployed-snapshot.txt` is historical only and must **not** be restored to reopen access; use only a known-good owner-only ruleset.
- Rollback indexes: restore the previous `firestore.indexes.json`, deploy indexes, and delete any extra composite indexes by ID if the CLI leaves them behind:

```powershell
curl -X DELETE `
  -H "Authorization: Bearer $env:GOOGLE_OAUTH_TOKEN" `
  "https://firestore.googleapis.com/v1/projects/geeta-enterprises-db551/databases/(default)/indexes/INDEX_ID"
```

- Rollback Hosting: use the Hosting release history in Firebase Console, or redeploy the previous `public/` snapshot. The installed Firebase CLI has no `hosting:rollback` command.
- Obtain `GOOGLE_OAUTH_TOKEN` in an authenticated environment such as Cloud Shell; never store or print it.

## Verification after a future deployment

1. `GET https://<BACKEND_HOST>/api/health` returns `status=ok`, `firebaseConfigured=true`.
2. Owner sign-in and `/api/auth/me` succeed; non-owner receives 403.
3. Protected pages render the shell, not a blank screen or recovery panel.
4. Reports return newest records without index warnings.
5. Browser DevTools confirms no direct Firestore business writes.
6. No real invoice, customer, or stock changes are made during verification; use isolated test products only.

## Remaining blockers

- No production backend HTTPS URL or Cloud Run service exists.
- Dockerfile and Cloud Run service template are prepared but the image has not been built/pushed and the service has not been deployed.
- No production Hosting origin is known. Replace `<FIREBASE_HOSTING_ORIGIN>` in `cloudrun/cloud-run-service.yaml` with the real HTTPS Hosting origin (for example `https://geeta-enterprises-db551.web.app`) before deploying; `GEETA_CONFIG.apiBase` can stay `/api` when using the Hosting rewrite.
- Firebase rules and indexes are not deployed.
- Firebase Web API key restrictions are not documented.
- No Firestore emulator/integration E2E coverage for money/stock/auth flows.
- Controlled UAT has not been performed.
