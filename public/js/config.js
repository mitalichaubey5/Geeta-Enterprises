// ============================================================
// Shared frontend configuration
// API_BASE is defined only here. Production supplies either /api
// behind Hosting or an HTTPS URL through window.GEETA_CONFIG.apiBase
// before modules load.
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

if (window.location.protocol === "https:" && isAbsoluteApiBase && !/^https:\/\//i.test(API_BASE)) {
    console.warn(
        "Geeta API base is not HTTPS. Production must use /api behind Hosting or an HTTPS backend URL."
    );
}
