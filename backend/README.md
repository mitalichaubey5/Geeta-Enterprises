# Geeta Enterprises API

Spring Boot 3.2.5 REST API for the Geeta Enterprises shop management frontend.

## Requirements

- Java 17 or newer
- Network access to Maven Central for the first build
- A Firebase service account for project `geeta-enterprises-db551`
- Firestore `(default)` in `asia-south1`

## Configuration

The API reads these environment variables:

| Variable | Default | Purpose |
| --- | --- | --- |
| `PORT` | `8080` | HTTP port |
| `FIREBASE_PROJECT_ID` | `geeta-enterprises-db551` | Firebase project |
| `GOOGLE_APPLICATION_CREDENTIALS` | empty | Absolute path to the service-account JSON file |
| `FIREBASE_ADMIN_ENABLED` | `true` | Set to `false` only for tests without Firebase |
| `APP_CORS_ALLOWED_ORIGINS` | local origins | Comma-separated frontend origins |
| `APP_TIMEZONE` | `Asia/Kolkata` | Shop date and report timezone |

A non-secret template is available at `backend/.env.example`. Credentials are loaded from `GOOGLE_APPLICATION_CREDENTIALS` first, then Google Application Default Credentials. Never commit a service-account file. The `.gitignore` ignores common credential filenames and the `backend/credentials/` directory.

Cloud Run is the proposed production host. See `DEPLOYMENT.md` for the Hosting rewrite and environment strategy; no backend has been deployed.

If Firebase cannot initialize, `/api/health` still returns `200` with `firebaseConfigured: false`. Protected routes return `503` until credentials are fixed.

## Firestore indexes

Ordered lists for sales, invoices, quotations, quotations by status, stock history, and notifications use the composite indexes in `firestore.indexes.json`. Deploy those indexes before production use. If an index is missing, the API logs a warning and falls back to an unordered capped read so the UI still loads, but the fallback may not return the newest records once a collection grows past the query limit.

## Run

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

The Maven wrapper downloads Maven 3.10.0. If Maven Central is unreachable, supply a temporary settings file with a reachable mirror:

```powershell
.\mvnw.cmd -s C:\path\to\maven-settings.xml spring-boot:run
```

## Test

```powershell
cd backend
.\mvnw.cmd test
```

Tests start the Spring context with `firebase.enabled=false`; they do not call Firebase. The transaction, authorization, and browser flows in `TESTING_CHECKLIST.md` require real credentials and a provisioned owner.

## Authentication

Every route except `GET /api/health` and CORS preflight requires:

```http
Authorization: Bearer <firebase-id-token>
```

The server verifies the token with Firebase Admin, then reads `owners/{uid}`. Access is granted only when the document exists, `role == "owner"`, and `active == true`. A missing or inactive owner receives `403`. An invalid or expired token receives `401`. Missing Firebase configuration receives `503`.

The browser never sends an owner ID. The server derives it from the verified token.

## Endpoints

### Auth and health

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/health` | Public health and Firebase configuration status |
| `GET` | `/api/auth/me` | Current verified owner profile |

### Dashboard

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/dashboard/summary` | KPIs, sales, attendance, stock history, low stock, six-month trend |
| `GET` | `/api/dashboard/recent-sales?limit=8` | Recent sales |
| `GET` | `/api/dashboard/low-stock?limit=50` | Active low-stock products |

### Products and stock

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/products?includeInactive=false&max=500` | Product list |
| `GET` | `/api/products?page=0&size=50` | Optional paginated response |
| `GET` | `/api/products/{id}` | One product |
| `POST` | `/api/products` | Create product and opening-stock history |
| `PUT` | `/api/products/{id}` | Update product; `stockReason` is required when quantity changes |
| `PATCH` | `/api/products/{id}/archive` | Archive product |
| `PATCH` | `/api/products/{id}/restore` | Restore product |
| `POST` | `/api/products/{id}/stock-adjustments` | Atomic manual stock change |

### Customers

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/customers?max=500` | Customer directory |
| `POST` | `/api/customers` | Create or reuse a customer by phone |
| `PUT` | `/api/customers/{id}` | Update customer |

### Sales and invoices

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/sales?max=500` | Sale list |
| `GET` | `/api/sales/{id}` | One sale |
| `POST` | `/api/sales` | Atomic sale creation |
| `POST` | `/api/sales/{id}/cancel` | Restore stock and cancel once |
| `GET` | `/api/invoices?max=500` | Invoice list |
| `GET` | `/api/invoices/{id}` | One invoice |

Sale creation requires `idempotencyKey`. The server recalculates line totals, discounts, GST, grand total, payment status, invoice number, and stock changes. A retry with the same key returns the existing sale with `duplicate: true` instead of creating another invoice.

`POST /api/sales` with a `quotationId` converts that quotation. The server ignores client-supplied items and customer data in that case and derives them from the stored quotation.

### Quotations

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/quotations?max=300` | Quotation list |
| `GET` | `/api/quotations/{id}` | One quotation |
| `POST` | `/api/quotations` | Create quotation |
| `PUT` | `/api/quotations/{id}` | Update quotation |
| `PATCH` | `/api/quotations/{id}/status` | Change status and append history |
| `POST` | `/api/quotations/{id}/convert` | Convert to sale |
| `POST` | `/api/quotations/{id}/cancel` | Cancel quotation |

### Workers and attendance

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/workers?includeInactive=false&max=500` | Worker list |
| `POST` | `/api/workers` | Create worker |
| `PUT` | `/api/workers/{id}` | Update worker |
| `PATCH` | `/api/workers/{id}/archive` | Archive worker |
| `PATCH` | `/api/workers/{id}/restore` | Restore worker |
| `GET` | `/api/attendance?date=YYYY-MM-DD&max=1000` | Attendance records |
| `POST` | `/api/attendance` | Save one or more attendance entries |
| `GET` | `/api/attendance/summary?month=YYYY-MM` | Monthly worker summary |

Attendance accepts only one record per worker per date. Re-saving updates the existing record.

### Reports

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/reports/sales?from=YYYY-MM-DD&to=YYYY-MM-DD` | Sales and GST report |
| `GET` | `/api/reports/inventory` | Inventory valuation |
| `GET` | `/api/reports/payments?from=...&to=...` | Payment and pending report |
| `GET` | `/api/reports/attendance?month=YYYY-MM` | Attendance report |
| `GET` | `/api/reports/stock-history?productId=...&from=...&to=...` | Stock movement report |

### Notifications and settings

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/notifications?max=300` | Notifications and low-stock sync |
| `PATCH` | `/api/notifications/{id}/read` | Mark read |
| `PATCH` | `/api/notifications/{id}/unread` | Mark unread |
| `PATCH` | `/api/notifications/read-all` | Mark all read |
| `DELETE` | `/api/notifications/{id}` | Delete an alert only |
| `POST` | `/api/notifications/sync` | Reconcile alerts with stock |
| `GET` | `/api/settings` | Shop settings |
| `PUT` | `/api/settings` | Update shop settings |

## Errors

Errors use a consistent JSON shape:

```json
{
  "timestamp": "2026-11-12T10:00:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Please correct the highlighted fields.",
  "path": "/api/sales",
  "fieldErrors": {
    "customer.name": "Customer name is required"
  }
}
```

Stack traces and Firebase internals are never returned to the client.

## Operational notes

- CORS is a strict allow-list. Bearer tokens are used, so credentials/cookies are disabled.
- Firestore queries are owner-scoped in application code and protected by owner-only rules once deployed.
- Financial documents and stock history are never deleted.
- Product and worker archive actions set `active: false`.
- Invoice and quotation counters are updated inside the same transaction as the business document.
- Do not deploy the backend or frontend without explicit owner approval.
