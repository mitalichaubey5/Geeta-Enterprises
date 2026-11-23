// Production API configuration example. Do NOT load this file as-is.
// Set this global before the ES modules load (for example, via an injected
// inline script in the HTML head or the deployment pipeline).
//
// Option A - recommended when Firebase Hosting rewrites /api/** to Cloud Run.
// Requests stay same-origin and no backend domain is invented here.
window.GEETA_CONFIG = { apiBase: "/api" };
//
// Option B - only if the frontend calls the Cloud Run URL directly.
// Replace the placeholder with the deployed HTTPS URL.
// window.GEETA_CONFIG = { apiBase: "https://<BACKEND_HOST>/api" };
