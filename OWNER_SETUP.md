# Owner Setup and Deployment Checklist

This project is prepared locally. Nothing in this guide has been deployed automatically.

## 1. Before changing production

- Keep the verified backup at `C:\Users\chaub\GE_BACKUP_2026-11-12`.
- Do not run `firebase deploy` until the new rules and login flow have been reviewed.
- Do not create fake products, sales, customers, workers, or payments for testing in the production project.

## 2. Enable an authentication provider

In Firebase Console → Authentication → Sign-in method:

1. Enable **Email/Password** for the owner account.
2. Optionally enable **Google** if the owner will use Google sign-in.
3. Phone OTP is not enabled or assumed by the app.

Do not enable public user registration in the app. The app has no sign-up form.

## 3. Create the owner account

In Firebase Console → Authentication → Users:

1. Add the owner's email and password, or have the owner sign in once with Google.
2. Copy the new user's UID.

## 4. Create the owner document

In Firestore → Data:

1. Create collection `owners`.
2. Create document with ID equal to the owner UID.
3. Add these fields:

| Field | Type | Value |
| --- | --- | --- |
| `name` | string | Owner's display name |
| `role` | string | `owner` |
| `active` | boolean | `true` |
| `createdAt` | timestamp | Current time (optional) |

The client intentionally cannot create or modify `owners` documents. This is what keeps shop data owner-only.

If the UID is not known, open `access-denied.html` after signing in. The page displays the signed-in UID and copies it. It does not grant access.

## 5. Configure the backend

The frontend now sends all critical writes to the Spring Boot API.

1. Download a Firebase Admin service-account key for `geeta-enterprises-db551` from Firebase Console → Project settings → Service accounts.
2. Store it outside this repository, for example `C:\secure\geeta-enterprises-db551-firebase-adminsdk.json`.
3. Set `GOOGLE_APPLICATION_CREDENTIALS` to that absolute path in the backend process environment.
4. Never commit the key. `.gitignore` already excludes common service-account filenames and `backend/credentials/`.
5. Start the backend from the project directory:

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

6. Confirm `http://localhost:8080/api/health` returns `200` and `firebaseConfigured: true`.
7. If the backend runs on another origin, set `APP_CORS_ALLOWED_ORIGINS` to the frontend origin(s), comma-separated.

Without credentials, protected API requests return `503`. The health endpoint still returns `200` with `firebaseConfigured: false`.

## 6. Deploy Firestore rules and indexes

Review these files first:

- `firestore.rules`
- `firestore.indexes.json`

Deploy these only after the backend is running and every `public/*.html` page points at it. The rules deny all browser writes, so an API-backed frontend is required for products, sales, settings, and attendance to be editable.

When ready, from the project directory:

```powershell
firebase deploy --only firestore:rules,firestore:indexes
```

This is a production change. Confirm the Firebase project is `geeta-enterprises-db551` before running it.

Local validation on 2026-11-12: `firebase deploy --only firestore:rules --dry-run` and `firebase deploy --only firestore:indexes --dry-run` completed successfully. Nothing has been deployed, and production rules and indexes are unchanged.

## 7. Deploy the web app (when approved)

The existing live site may contain older data and code. Do not overwrite it until the owner explicitly approves deployment. The backend also needs an approved hosting target before the deployed frontend can use it.

1. Point the `geeta-api-base` meta tag in every `public/*.html` page at the approved HTTPS backend URL.
2. Confirm that URL is present in `APP_CORS_ALLOWED_ORIGINS` on the backend.
3. Then deploy hosting:

```powershell
firebase deploy --only hosting
```

After deployment, the owner should sign in and confirm the dashboard loads.

## 8. Configure Authentication domains

In Firebase Console → Authentication → Settings → Authorized domains:

- Confirm the production hosting domain is present.
- Confirm `localhost` is present only if local testing is needed.
- Remove domains that are no longer used.

## 9. First sign-in checks

1. Start the backend and confirm `/api/health` reports `firebaseConfigured: true`.
2. Serve the frontend over HTTP and open the hosting or local URL.
3. Sign in with the owner account.
4. If access is denied, confirm the backend is running, `/api/health` reports `firebaseConfigured: true`, and `owners/{uid}` exists with `role == "owner"` and `active == true`.
5. Confirm the dashboard loads without a network or CORS error.
6. Open Settings and save the shop name, address, phone, GSTIN, UPI ID, and invoice prefix.
7. Create one real product only when the owner is ready to use the system.
8. Create a bill only with real business data.

## 10. Security checks

- Confirm a non-owner account cannot access the API; the backend must return `403`.
- Confirm an unsigned request to `/api/products` returns `401`, or `503` while Firebase Admin is misconfigured.
- Confirm a non-owner account cannot read products, sales, settings, or customers in Firestore.
- Confirm the browser cannot create `owners/{uid}`.
- Confirm browser writes to business collections are denied; only the backend service account writes.
- Confirm invoice and sale documents cannot be deleted from the client.
- Confirm stock history cannot be updated or deleted from the client.
- Keep service-account JSON files outside the repository and restricted to trusted administrators.
- Keep Firebase Console access limited to trusted administrators.

## 11. Rollback

If a local code change must be reverted:

1. Compare with `C:\Users\chaub\GE_BACKUP_2026-11-12`.
2. Restore only the affected files.
3. Do not restore old Firestore rules unless the security impact is understood.
4. Database changes are not automatically reversible. Take an export before any production migration or bulk data change.
