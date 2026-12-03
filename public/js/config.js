// ============================================================
// Shared frontend configuration
// API_BASE is defined only here. Production must explicitly set
// window.GEETA_CONFIG.apiBase to the HTTPS OCI API URL before modules load.
// Relative /api is supported only when explicitly configured and the frontend
// and API share one origin. Firebase Hosting does not proxy /api to OCI.
// ============================================================

const LOCAL_DEFAULT_API_BASE = "http://localhost:8080/api";

function resolveApiBase() {
    const configured =
        window.GEETA_CONFIG?.apiBase
        || window.GEETA_API_BASE
        || document.querySelector('meta[name="geeta-api-base"]')?.getAttribute("content")
        || LOCAL_DEFAULT_API_BASE;

    return String(configured).trim().replace(/\/+$/, "") || LOCAL_DEFAULT_API_BASE;
}

export const API_BASE = resolveApiBase();

const isAbsoluteApiBase = /^[a-z][a-z0-9+.-]*:\/\//i.test(API_BASE)
    || API_BASE.startsWith("//");

if (window.location.protocol === "https:" && API_BASE === LOCAL_DEFAULT_API_BASE) {
    console.warn(
        "Geeta API base is still localhost. Set window.GEETA_CONFIG.apiBase to the deployed HTTPS OCI API URL before module scripts load."
    );
} else if (window.location.protocol === "https:" && isAbsoluteApiBase && !/^https:\/\//i.test(API_BASE)) {
    console.warn(
        "Geeta API base is not HTTPS. Production must use the deployed HTTPS OCI API URL."
    );
}
