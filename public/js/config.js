// ============================================================
// Shared frontend configuration
// API_BASE is defined only here. Production supplies an HTTPS
// value through window.GEETA_CONFIG.apiBase before modules load.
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

if (window.location.protocol === "https:" && !/^https:\/\//i.test(API_BASE)) {
    console.warn(
        "Geeta API base is not HTTPS. Production must set window.GEETA_CONFIG.apiBase to an HTTPS backend URL."
    );
}
