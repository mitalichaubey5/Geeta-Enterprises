// ============================================================
// Shared REST API client
// The Firebase ID token is attached to every protected request.
// Critical business data is read and written by the Spring Boot API,
// never directly by this browser module.
// ============================================================

import { auth } from "./firebase.js";
import { waitForAuthState, signOutSession } from "./auth.js";

const metaBase = document.querySelector('meta[name="geeta-api-base"]')?.getAttribute("content");
export const API_BASE = (window.GEETA_API_BASE || metaBase || "http://localhost:8080/api").replace(/\/+$/, "");

export class ApiError extends Error {
    constructor(message, { status = 0, fieldErrors = null, path = "" } = {}) {
        super(message);
        this.name = "ApiError";
        this.status = status;
        this.fieldErrors = fieldErrors;
        this.path = path;
    }
}

function queryString(params = {}) {
    const query = new URLSearchParams();
    Object.entries(params).forEach(([key, value]) => {
        if (value === undefined || value === null || value === "") return;
        query.set(key, String(value));
    });
    const text = query.toString();
    return text ? `?${text}` : "";
}

function currentPage() {
    return `${window.location.pathname.split("/").pop() || "dashboard.html"}${window.location.search}`;
}

async function redirectToLogin() {
    if (window.location.pathname.endsWith("login.html")) return;
    try {
        await signOutSession();
    } catch {
        // Continue to the login page even if Firebase sign-out fails.
    }
    const next = encodeURIComponent(currentPage());
    window.location.replace(`login.html?next=${next}`);
}

async function request(path, { method = "GET", body, headers = {}, authRequired = true } = {}) {
    const requestHeaders = { Accept: "application/json", ...headers };
    if (authRequired) {
        const user = auth.currentUser || await waitForAuthState();
        if (!user) {
            await redirectToLogin();
            throw new ApiError("Sign in is required.", { status: 401, path });
        }
        const token = await user.getIdToken();
        requestHeaders.Authorization = `Bearer ${token}`;
    }
    if (body !== undefined) {
        requestHeaders["Content-Type"] = "application/json";
    }

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 30000);
    let response;
    try {
        response = await fetch(`${API_BASE}${path}`, {
            method,
            headers: requestHeaders,
            body: body === undefined ? undefined : JSON.stringify(body),
            signal: controller.signal
        });
    } catch (error) {
        clearTimeout(timer);
        if (error.name === "AbortError") {
            throw new ApiError("The server took too long to respond. Please try again.", { path });
        }
        throw new ApiError(`Cannot reach the API server at ${API_BASE}. Is the Spring Boot backend running?`, { path });
    }
    clearTimeout(timer);

    const text = await response.text();
    let payload = null;
    if (text) {
        try {
            payload = JSON.parse(text);
        } catch {
            payload = { message: text };
        }
    }

    if (!response.ok) {
        if (response.status === 401 && authRequired) {
            await redirectToLogin();
        }
        throw new ApiError(
            payload?.message || `Request failed with HTTP ${response.status}.`,
            {
                status: response.status,
                fieldErrors: payload?.fieldErrors || null,
                path
            }
        );
    }

    return payload;
}

export const api = {
    get: (path, params) => request(`${path}${queryString(params)}`),
    post: (path, body) => request(path, { method: "POST", body }),
    put: (path, body) => request(path, { method: "PUT", body }),
    patch: (path, body) => request(path, { method: "PATCH", body }),
    delete: (path) => request(path, { method: "DELETE" }),

    me: () => request("/auth/me"),
    health: () => request("/health", { authRequired: false }),

    dashboardSummary: () => request("/dashboard/summary"),
    dashboardRecentSales: (limit = 8) => request("/dashboard/recent-sales" + queryString({ limit })),
    dashboardLowStock: (limit = 50) => request("/dashboard/low-stock" + queryString({ limit })),

    listProducts: ({ includeInactive = false, max = 500, page, size } = {}) =>
        request("/products" + queryString({ includeInactive, max, page, size })),
    getProduct: (id) => request(`/products/${encodeURIComponent(id)}`),
    createProduct: (body) => request("/products", { method: "POST", body }),
    updateProduct: (id, body) => request(`/products/${encodeURIComponent(id)}`, { method: "PUT", body }),
    archiveProduct: (id) => request(`/products/${encodeURIComponent(id)}/archive`, { method: "PATCH" }),
    restoreProduct: (id) => request(`/products/${encodeURIComponent(id)}/restore`, { method: "PATCH" }),
    adjustStock: (id, body) => request(`/products/${encodeURIComponent(id)}/stock-adjustments`, { method: "POST", body }),

    listCustomers: (max = 500) => request("/customers" + queryString({ max })),
    createCustomer: (body) => request("/customers", { method: "POST", body }),
    updateCustomer: (id, body) => request(`/customers/${encodeURIComponent(id)}`, { method: "PUT", body }),

    listSales: (max = 500) => request("/sales" + queryString({ max })),
    getSale: (id) => request(`/sales/${encodeURIComponent(id)}`),
    createSale: (body) => request("/sales", { method: "POST", body }),
    cancelSale: (id, reason) => request(`/sales/${encodeURIComponent(id)}/cancel`, { method: "POST", body: { reason } }),

    listInvoices: (max = 500) => request("/invoices" + queryString({ max })),
    getInvoice: (id) => request(`/invoices/${encodeURIComponent(id)}`),

    listQuotations: (max = 300) => request("/quotations" + queryString({ max })),
    getQuotation: (id) => request(`/quotations/${encodeURIComponent(id)}`),
    createQuotation: (body) => request("/quotations", { method: "POST", body }),
    updateQuotation: (id, body) => request(`/quotations/${encodeURIComponent(id)}`, { method: "PUT", body }),
    updateQuotationStatus: (id, status) => request(`/quotations/${encodeURIComponent(id)}/status`, { method: "PATCH", body: { status } }),
    convertQuotation: (id, body) => request(`/quotations/${encodeURIComponent(id)}/convert`, { method: "POST", body }),
    cancelQuotation: (id, reason) => request(`/quotations/${encodeURIComponent(id)}/cancel`, { method: "POST", body: { reason } }),

    listWorkers: ({ includeInactive = false, max = 500 } = {}) =>
        request("/workers" + queryString({ includeInactive, max })),
    createWorker: (body) => request("/workers", { method: "POST", body }),
    updateWorker: (id, body) => request(`/workers/${encodeURIComponent(id)}`, { method: "PUT", body }),
    archiveWorker: (id) => request(`/workers/${encodeURIComponent(id)}/archive`, { method: "PATCH" }),
    restoreWorker: (id) => request(`/workers/${encodeURIComponent(id)}/restore`, { method: "PATCH" }),

    listAttendance: ({ date = "", month = "", max = 1000 } = {}) =>
        request("/attendance" + queryString({ date, month, max })),
    saveAttendance: (body) => request("/attendance", { method: "POST", body }),
    attendanceSummary: (month = "") => request("/attendance/summary" + queryString({ month })),

    salesReport: ({ from = "", to = "" } = {}) => request("/reports/sales" + queryString({ from, to })),
    inventoryReport: () => request("/reports/inventory"),
    paymentsReport: ({ from = "", to = "" } = {}) => request("/reports/payments" + queryString({ from, to })),
    attendanceReport: (month = "") => request("/reports/attendance" + queryString({ month })),
    stockHistoryReport: ({ productId = "", from = "", to = "" } = {}) =>
        request("/reports/stock-history" + queryString({ productId, from, to })),

    listNotifications: (max = 300) => request("/notifications" + queryString({ max })),
    markNotificationRead: (id) => request(`/notifications/${encodeURIComponent(id)}/read`, { method: "PATCH" }),
    markNotificationUnread: (id) => request(`/notifications/${encodeURIComponent(id)}/unread`, { method: "PATCH" }),
    markAllNotificationsRead: () => request("/notifications/read-all", { method: "PATCH" }),
    deleteNotification: (id) => request(`/notifications/${encodeURIComponent(id)}`, { method: "DELETE" }),
    syncNotifications: () => request("/notifications/sync", { method: "POST" }),

    getSettings: () => request("/settings"),
    updateSettings: (body) => request("/settings", { method: "PUT", body })
};

export function apiErrorMessage(error) {
    if (error?.name === "ApiError") {
        if (error.status === 403) {
            return "This account is not authorised as an active owner. Check owners/{uid} in Firebase Console.";
        }
        if (error.status === 503) {
            return error.message || "The backend is not connected to Firebase.";
        }
        return error.message;
    }
    return error?.message || "Something went wrong. Please try again.";
}
