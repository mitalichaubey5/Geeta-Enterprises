# Geeta Enterprises Shop Management

Owner-only shop management system built with a responsive HTML/CSS/vanilla-JavaScript ES-module frontend and a Spring Boot REST API.

**Stack:** Java 17, Spring Boot 3.2.5, Spring Security, Firebase Admin SDK 9.3.0, Cloud Firestore, Firebase Authentication, Firebase JS SDK 10.12.2, Maven wrapper, Docker, and Firebase Hosting-compatible static files.

**Implemented features:** owner sign-in and authorization, dashboard, customer directory with deterministic phone reservation keys, stock/inventory and history, GST invoicing with transactional stock deduction, quotations and conversion, workers and attendance, date-range reports, low-stock notifications, shop settings, UPI QR payment, and a nonce-verified owner email-change flow.

Firebase Authentication signs the owner in. The browser sends the Firebase ID token to the backend. The backend verifies the token, checks `owners/{uid}` for `role = "owner"` and `active = true`, and then performs all critical Firestore reads and writes with the Admin SDK.

## Pages

| Page | Purpose |
| --- | --- |
| `public/index.html` | Public landing page |
| `public/login.html` | Owner sign-in |
| `public/access-denied.html` | Safe owner provisioning instructions |
| `public/dashboard.html` | Live business overview |
| `public/customers.html` | Customer directory and phone uniqueness checks |
| `public/stock.html` | Inventory and stock history |
| `public/billing.html` | Create GST invoices |
| `public/invoice.html` | Invoice history, print, cancel |
| `public/quotation.html` | Quotations and conversion |
| `public/workers.html` | Workers and attendance |
| `public/reports.html` | Date-range business reports |
| `public/notifications.html` | Low-stock notifications |
| `public/admin-settings.html` | Shop settings |
| `public/qr-payment.html` | UPI QR generated from saved settings |
| `public/404.html` | Custom not-found page |

## Architecture

### Frontend

- `public/js/firebase.js` — the only Firebase initialisation.
- `public/js/auth.js` — Firebase sign-in and owner guard. It verifies the signed-in owner through the backend `/api/auth/me` endpoint; the browser does not read Firestore for authentication.
- `public/js/api.js` — shared REST client. Attaches the Firebase Bearer token, handles timeouts, JSON errors, login redirects, and field errors.
- `public/js/customers.js` — customer directory UI and customer phone uniqueness feedback.
- `public/js/data.js` — compatibility data layer. Every export used by the pages now calls the backend API; it no longer performs Firestore writes.
- `public/js/layout.js` — shared sidebar, top bar, and page shell.
- `public/js/ui.js` — formatting, dialogs, toasts, and state helpers.
- `public/js/billing-calc.js` — client-side invoice preview for item/invoice discounts and CGST/SGST/IGST.
- `public/js/invoice-print.js` — printable invoice and quotation documents.
- `public/css/app.css` — shared responsive design system.
- `public/css/auth.css` — sign-in and access screens.

`public/js/config.js` defines the API base once. Local development defaults to `http://localhost:8080/api`. Production sets `window.GEETA_CONFIG.apiBase` to `/api` behind the Firebase Hosting rewrite, or to an HTTPS backend URL when calling Cloud Run directly, before the modules load. All requests use `public/js/api.js`; HTML pages contain no hardcoded API URLs. See `DEPLOYMENT.md`.

### Backend

- `backend/src/main/java/com/geeta/enterprises/config` — Firebase Admin, CORS, and Jackson configuration.
- `backend/src/main/java/com/geeta/enterprises/security` — Bearer-token verification and owner-only authorization.
- `backend/src/main/java/com/geeta/enterprises/controller` — REST endpoints.
- `backend/src/main/java/com/geeta/enterprises/service` — business rules, transactions, totals, and orchestration.
- `backend/src/main/java/com/geeta/enterprises/repository` — owner-scoped Firestore access.
- `backend/src/main/java/com/geeta/enterprises/dto` — validated request and response records.
- `backend/src/main/java/com/geeta/enterprises/exception` — safe JSON error handling.
- `backend/src/main/java/com/geeta/enterprises/util` — dates, money rounding, ids, and Firestore helpers.

`backend/README.md` lists the API surface and local run instructions.

A separate `render-test` Spring profile is included for a Firebase-isolated Render Free smoke test. It binds to `0.0.0.0` and the platform-provided `PORT`, disables Firebase Admin, denies every business API, and exposes only `GET /api/health`. It is configured by `render.yaml` and must never be used with production credentials.

## Local development

### 1. Backend

Requirements: Java 17+ and network access to Maven Central. The Maven wrapper is committed, so a system Maven install is not required.

```powershell
$env:GOOGLE_APPLICATION_CREDENTIALS = "C:\secure\geeta-enterprises-db551-firebase-adminsdk-xxxxx.json"
cd backend
.\mvnw.cmd spring-boot:run
```

If Maven Central is unreliable on the current network, pass a temporary settings file:

```powershell
.\mvnw.cmd -s C:\path\to\maven-settings.xml spring-boot:run
```

Health check:

```powershell
Invoke-RestMethod http://localhost:8080/api/health
```

`firebaseConfigured` must be `true` before protected endpoints work. Without credentials, `/api/health` still returns `200`, but protected requests return `503`.

### 2. Frontend

Serve `public/` from a local web server instead of opening the HTML files directly:

```powershell
npx http-server public -p 5500 -c-1
```

Open `http://localhost:5500/login.html`. The default CORS allow-list includes `http://localhost:5500` and `http://127.0.0.1:5500`. Configure extra origins with `APP_CORS_ALLOWED_ORIGINS`.

### 3. Tests

```powershell
cd backend
.\mvnw.cmd test
cd ..
node --experimental-default-type=module tests\frontend\billing-calc.test.mjs
node --experimental-default-type=module tests\frontend\customer-regression.test.mjs
```

The backend suite currently has 86 tests. It covers health, protected-endpoint rejection without a token, Render test-profile isolation, idempotency-id determinism, money rounding, date helpers, item/invoice discount allocation, customer phone reservation behavior, CGST/SGST versus IGST totals, and sale/cancellation flows. The published frontend tests cover invoice arithmetic, Reports date parsing, and customer regressions. An owner-specific authentication regression check is kept local because it references owner-specific fixture data and is not published. Firebase integration and full browser flows require credentials and are listed in `TESTING_CHECKLIST.md`.

## Security and data safety

- The browser never supplies a trusted owner UID. The backend takes it from the verified Firebase token.
- Every protected request requires a valid Firebase ID token and an active `owners/{uid}` document.
- Firestore rules allow the owner to read their own scoped records, but deny all browser writes. Only the backend service account writes business data.
- Sales, stock checks, totals, tax, stock deductions, sale and invoice writes, stock history, invoice counters, and low-stock notifications happen in one Firestore transaction.
- Client totals and client invoice numbers are ignored. The backend recalculates every line and assigns invoice numbers from a transactional counter.
- A client idempotency key produces a deterministic sale ID. Retries return the existing sale instead of duplicating invoices or deducting stock twice.
- Cancelling a sale restores stock exactly once and keeps the sale and invoice in history.
- Quotation conversion derives items and customer data from the stored quotation and marks the quotation converted in the same transaction.
- Attendance writes use one deterministic record per worker and date; saving again updates the existing record.
- Products and workers are archived, never deleted. Financial records and stock history are never deleted.
- Service-account JSON files are ignored by `.gitignore` and are never logged.

## Documentation

- `DEPLOYMENT.md` — configuration, Hosting/Cloud Run plan, Firestore deploy commands, verification, and rollback.
- `CLOUD_RUN.md` — Phase 2C container, IAM, cost, and next-stage deployment commands.
- `OCI_DEPLOYMENT.md` — Phase 2D OCI Always Free ARM64, Docker Compose, Nginx HTTPS, backup, and cost-control guide.
- `render.yaml` — isolated Render Free test-only Blueprint; Firebase Admin is disabled and only the health endpoint is exposed.
- `OWNER_SETUP.md` — Firebase Console setup and deployment checklist.
- `CUSTOMER_PHONE_UNIQUENESS.md` — deterministic owner-scoped customer phone reservation design.
- `backend/README.md` — backend configuration, endpoint list, and operational notes.
- `DATABASE_SCHEMA.md` — Firestore fields and indexes.
- `TESTING_CHECKLIST.md` — required runtime walkthrough.

## Deployment status

The local code has **not** been deployed. Firebase Hosting, Cloud Run, OCI, and Render configurations are prepared only; no live backend, site, production Firestore data, rules, or indexes were created or modified by this repository work. The `render-test` profile is intended only for an isolated health-only smoke test with no Firebase credentials. Do not run `firebase deploy`, create cloud resources, or change production data without explicit owner approval.
