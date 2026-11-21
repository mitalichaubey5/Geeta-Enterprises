# Testing Checklist

Runtime testing requires the Firebase Console setup in `OWNER_SETUP.md`, a provisioned owner, and a running Spring Boot backend. The authentication path has been verified against the production Firebase project and the running backend. The remaining unchecked items still require a real owner password or an approved deployment.

## Verification results

- [x] Backup verified at `C:\Users\chaub\GE_BACKUP_2026-11-12` (43 files).
- [x] Backend tests pass (5 tests, 0 failures, 0 errors).
- [x] Backend package builds as `backend\target\enterprises-api-1.0.0.jar`.
- [x] Packaged API starts with Firebase disabled; `/api/health` returns `200` with `firebaseConfigured: false`.
- [x] Protected API routes return a safe `503` JSON error when Firebase credentials are absent.
- [x] `firestore.rules` and `firestore.indexes.json` pass Firebase CLI dry-run validation. Nothing was deployed.
- [x] All frontend modules pass Node syntax checks, JSON configs parse, and all 14 HTML pages include the API base meta tag.
- [x] Production Firebase Auth account found for the owner email; UID matches `M4XCgkQYsgNiSxlxGlz9ELwlJb62` and the password provider is present.
- [x] Email/Password provider probe with a deliberately wrong password returned `INVALID_LOGIN_CREDENTIALS`, confirming the provider is enabled. No successful password sign-in was attempted.
- [x] A production owner ID token was accepted by the running `/api/auth/me` endpoint (`200`, `role: owner`).
- [x] Missing and malformed Bearer tokens returned `401`; an authenticated non-owner returned `403`. The temporary non-owner probe user was deleted.
- [x] Chrome headless signed in with a production custom token and reached `dashboard.html`; the frontend owner guard used `/api/auth/me` successfully.
- [x] Chrome headless submitted the real login form with a temporary non-owner email/password account. Firebase Authentication signed in, the frontend sent the ID token to `/api/auth/me`, the backend returned `403`, and the page displayed the non-owner message. The temporary account was deleted.
- [x] A direct browser read of `owners/{uid}` returned `403`; the frontend no longer depends on that read for login.
- [x] CORS preflight from `http://localhost:5500` returned the expected allow-origin headers; an unapproved origin was rejected.
- [ ] Full email/password sign-in with the real owner password. The password was not available during verification, so this item is still unverified.

## Preconditions

- [x] Backup verified at `C:\Users\chaub\GE_BACKUP_2026-11-12`.
- [x] Email/Password provider enabled.
- [x] `owners/{uid}` exists with `role: "owner"` and `active: true`.
- [x] `GOOGLE_APPLICATION_CREDENTIALS` is configured for the running backend.
- [x] Backend is running and `/api/health` reports `firebaseConfigured: true`.
- [x] Frontend is served over HTTP on an origin allowed by `APP_CORS_ALLOWED_ORIGINS`.
- [x] Every page's `geeta-api-base` meta tag points at the running backend.
- [ ] `firestore.rules` deployed. Deployment has not been approved or performed.
- [ ] `firestore.indexes.json` deployed, or index-free queries are acceptable for the current data size. Deployment has not been approved or performed.
- [x] Test account is an authorised owner.
- [ ] Browser console and network panel are open and clear before each remaining manual test.

## Authentication and access control

- [ ] Visiting `dashboard.html` while signed out redirects to `login.html`.
- [ ] Signing in with a valid owner account opens the requested page or dashboard.
- [ ] Wrong password shows a clear error and does not reveal whether an email exists.
- [ ] Google sign-in works only if the provider is enabled.
- [ ] A signed-in non-owner account is redirected to `access-denied.html`.
- [ ] `access-denied.html` shows the correct UID and does not expose shop records.
- [ ] Logout clears the session and redirects to login.
- [ ] Refreshing a protected page keeps the owner signed in.
- [x] `firebase-config.js` and `firebaseauth.js` no longer initialise Firebase separately.
- [ ] A non-owner cannot read products in the browser console.
- [x] `GET /api/auth/me` without a Bearer token returns `401`; a malformed Bearer token also returns `401`.
- [x] A signed-in non-owner calling `/api/auth/me` receives `403`.
- [x] With Firebase Admin credentials missing, protected routes return `503` and `/api/health` still returns `200`.
- [x] Browser writes go to the REST API, not directly to Firestore. The owner guard uses `GET /api/auth/me` with `Authorization: Bearer <ID_TOKEN>` and no longer needs a direct Firestore owner read.
- [ ] An owner attempt to write a product, sale, or settings document directly in the browser console is denied by Firestore rules.

## Dashboard

- [ ] Loading state appears and is replaced by real data.
- [ ] Today's sales count and value match invoices dated today.
- [ ] Pending payment total matches unpaid balances.
- [ ] Low-stock table matches products at or below minimum stock.
- [ ] Today's attendance counts match saved attendance.
- [ ] Monthly trend shows the last six months without console errors.
- [ ] Recent invoice links open the matching invoice.
- [ ] Refresh button reloads the data.
- [ ] Error state appears if the backend API is unavailable or returns an error.

## Inventory

- [ ] Add product with valid name, category, unit, quantities, and prices.
- [ ] Empty or invalid fields are rejected before saving.
- [ ] Opening stock appears in stock history when quantity is greater than zero.
- [ ] Duplicate product names are allowed only intentionally.
- [ ] Search, category filter, sort, and archived toggle work without losing event handlers.
- [ ] Editing quantity creates a stock history record with the reason.
- [ ] Manual adjustment with reason updates stock and history.
- [ ] A negative resulting stock is blocked.
- [ ] Archive hides the product from billing but keeps history.
- [ ] Restore makes the product available again.
- [ ] No product delete action exists.

## Billing and sales

- [ ] Customer name is required.
- [ ] Products with zero stock cannot be added.
- [ ] Quantity above available stock is blocked in the UI and by the transaction.
- [ ] Line quantity, rate, discount, and GST changes update totals correctly.
- [ ] Item discounts and an invoice-level discount update the taxable amount correctly.
- [ ] Invoice discount is allocated proportionally before GST and the bidirectional totals match.
- [ ] Intra-state invoices show CGST + SGST; inter-state invoices show IGST only.
- [ ] CGST + SGST equals total GST on intra-state invoices.
- [ ] Amount received updates balance due and change due.
- [ ] Save button is disabled while saving.
- [ ] Double-clicking Save creates exactly one invoice and one stock deduction.
- [ ] Invoice number is assigned exactly once.
- [ ] Sale and invoice documents share the same ID.
- [ ] Stock history records a negative movement for each sold item.
- [ ] Low-stock notification is created or reopened when stock reaches the threshold.
- [ ] A failed save leaves no partial sale and no stock change.
- [ ] Saved invoice can be printed or saved as PDF.
- [ ] WhatsApp link contains the correct invoice number, amount, paid amount, and balance.
- [ ] Clear bill asks for confirmation and resets the form.
- [ ] Recent invoice list shows the new invoice.

## Invoices and cancellation

- [ ] Invoice list loads with pagination.
- [ ] Search by invoice number, customer, and phone works.
- [ ] Date and status filters work.
- [ ] View opens the correct invoice.
- [ ] Print and WhatsApp actions use the correct invoice.
- [ ] Cancel requires a reason.
- [ ] Cancellation restores every sold quantity exactly once.
- [ ] Cancellation creates stock history entries.
- [ ] Cancelled invoice remains in history with its reason.
- [ ] Cancelling the same sale twice is blocked.
- [ ] Invoice and sale cannot be deleted.

## Quotations

- [ ] Create a quotation without changing stock.
- [ ] Quotation number increments exactly once.
- [ ] Edit quotation details and items.
- [ ] Status changes are appended to status history.
- [ ] Print/PDF shows quotation wording and does not show fake payment details.
- [ ] WhatsApp quote link uses quotation wording and validity date.
- [ ] Cancel quotation keeps it in history.
- [ ] Converted quotation opens billing with customer and items loaded.
- [ ] Saving the converted sale marks the quotation converted in the same transaction.
- [ ] Saving the same conversion twice does not deduct stock twice.
- [ ] Converted quotation can no longer be edited or cancelled.
- [ ] Quotation status history shows conversion and sale number.

## Workers and attendance

- [ ] Add, edit, archive, and restore a worker.
- [ ] Archived worker disappears from daily attendance but past attendance remains.
- [ ] Attendance can only be saved for today or a past date.
- [ ] Present, Absent, and Half-day selections save correctly.
- [ ] Saving the same worker/date twice updates the existing record.
- [ ] No duplicate attendance document is created.
- [ ] Monthly summary counts match saved records.
- [ ] No salary or wage values are calculated or displayed.

## Notifications

- [ ] Notification page loads real notifications only.
- [ ] Low-stock alerts are created without duplicates.
- [ ] Check stock creates/resolves alerts from current product stock.
- [ ] Mark read and mark unread update the badge and list.
- [ ] Mark all read updates every unread notification.
- [ ] Delete notification removes only the alert, not business data.
- [ ] Filters and search work.
- [ ] No invented salary or payment notifications appear.

## Reports

- [ ] Date range applies to all report tabs without a `toDate is not a function` error.
- [ ] Sales totals exclude cancelled sales.
- [ ] Reports accept Firestore timestamps, ISO strings, and JavaScript dates.
- [ ] Daily sales, GST, and pending totals match invoices.
- [ ] Inventory cost and retail values match product quantities and prices.
- [ ] Low-stock report matches inventory thresholds.
- [ ] Pending payment report matches invoice balances.
- [ ] Attendance report matches saved attendance.
- [ ] Stock movement report matches history.
- [ ] CSV export downloads the visible report data.
- [ ] Print report is readable.

## Settings

- [ ] Settings load from Firestore.
- [ ] Saving shop identity updates the sidebar brand after reload.
- [ ] Phone, GSTIN, email, and logo URL validation works.
- [ ] Invoice and quotation prefixes are saved.
- [ ] Counter preview matches the next expected number.
- [ ] Password reset sends only to the signed-in owner email.
- [ ] Owner UID is displayed but cannot be edited.
- [ ] Refreshing the page keeps saved settings.

## UI and responsiveness

- [ ] Desktop sidebar collapses and expands.
- [ ] Mobile drawer opens, closes on overlay click, and closes on navigation.
- [ ] Tables scroll horizontally on narrow screens.
- [ ] Forms and modals fit a phone screen.
- [ ] Toast messages appear for success and error states.
- [ ] Confirmation appears before destructive or financial actions.
- [ ] Empty, loading, and error states are visible.
- [ ] All icons and fonts load without 404 errors.
- [ ] No inline event handler executes untrusted data.

## Final data-integrity checks

- [ ] Product stock equals the sum of all stock history changes, starting from zero.
- [ ] Every completed sale has a matching invoice.
- [ ] Every invoice has a matching sale.
- [ ] Cancelled sales have restored stock and are excluded from sales reports.
- [ ] Converted quotations have exactly one sale.
- [ ] Attendance has at most one record per worker/date.
- [ ] No financial document was deleted.
- [ ] Browser console has no errors after a full walkthrough.
- [ ] Firestore rules still reject a non-owner account.
