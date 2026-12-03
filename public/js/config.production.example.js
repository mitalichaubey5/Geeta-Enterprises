// Production API configuration example. Do NOT load this file as-is.
// Set this global before the ES modules load (for example, via an injected
// inline script in the HTML head or the deployment pipeline).
//
// Option A - REQUIRED for Firebase Hosting frontend + OCI backend.
// Replace the placeholder with the real deployed HTTPS OCI API origin.
window.GEETA_CONFIG = { apiBase: "https://api.example.com/api" };
//
// Option B - only if a separate reverse proxy serves the frontend and API
// from the same origin. Firebase Hosting does not proxy /api to OCI.
// window.GEETA_CONFIG = { apiBase: "/api" };
