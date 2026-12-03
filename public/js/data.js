// ============================================================
// Frontend data layer
// All reads and writes go through the Spring Boot REST API.
// The browser never performs critical Firestore writes.
// ============================================================

import { api, apiErrorMessage, ApiError } from "./api.js";

export const COLLECTIONS = Object.freeze({
    owners: "owners",
    settings: "settings",
    products: "products",
    customers: "customers",
    sales: "sales",
    invoices: "invoices",
    quotations: "quotations",
    workers: "workers",
    attendance: "attendance",
    stockHistory: "stockHistory",
    notifications: "notifications"
});

export const DEFAULT_SETTINGS = Object.freeze({
    shopName: "Geeta Enterprises",
    tagline: "Glass • Aluminium • Hardware",
    address: "",
    phone: "",
    email: "",
    gstin: "",
    logoUrl: "",
    upiId: "",
    invoicePrefix: "GE",
    invoiceStartNumber: 1,
    invoiceCounter: 0,
    quotationPrefix: "QTN",
    quotationCounter: 0,
    defaultGstRate: 18,
    defaultTaxType: "intra",
    currency: "INR",
    invoiceTerms: "Goods once sold will not be taken back. Thank you for your business.",
    lowStockAlerts: true
});

const PRODUCT_CATEGORIES = ["Glass", "Aluminium", "Hardware", "Other"];
const UNITS = ["Piece", "Square Feet", "Feet", "Kilogram", "Sheet", "Bundle", "Metre", "Other"];

export { PRODUCT_CATEGORIES, UNITS, ApiError };

function newId() {
    return crypto.randomUUID ? crypto.randomUUID() : `sale-${Date.now()}-${Math.random().toString(16).slice(2)}`;
}

function assert(condition, message) {
    if (!condition) throw new Error(message);
}

export async function getSettings() {
    return api.getSettings();
}

export async function ensureSettings() {
    return api.getSettings();
}

export async function saveSettings(patch) {
    return api.updateSettings(patch);
}

export async function listProducts({ includeInactive = false, max = 500 } = {}) {
    return api.listProducts({ includeInactive, max });
}

export async function getProduct(productId) {
    return api.getProduct(productId);
}

export async function createProduct(input) {
    const result = await api.createProduct(input);
    return result.id;
}

export async function updateProduct(productId, input) {
    return api.updateProduct(productId, input);
}

export async function setProductActive(productId, active) {
    return active ? api.restoreProduct(productId) : api.archiveProduct(productId);
}

export async function adjustStock({ productId, quantityChange, reason, type = "adjustment" }) {
    assert(Number(quantityChange) !== 0, "Enter a stock quantity to add or remove.");
    assert(String(reason || "").trim(), "A reason is required for a manual stock change.");
    return api.adjustStock(productId, {
        quantityChange: Number(quantityChange),
        reason: String(reason).trim(),
        type
    });
}

export async function upsertCustomer(customer) {
    if (!String(customer?.name || "").trim() && !String(customer?.phone || "").trim()) return null;
    const result = await api.createCustomer(customer);
    return result.id;
}

export async function listCustomers(max = 500) {
    return api.listCustomers(max);
}

export async function createSale({
    saleId,
    customer = {},
    items,
    paymentMethod = "Cash",
    amountReceived = 0,
    invoiceDiscount = 0,
    taxType = "intra",
    billDate,
    notes = "",
    quotationId = null
}) {
    assert(Array.isArray(items) && items.length > 0, "Add at least one product to the bill.");
    assert(String(customer.name || "").trim(), "Customer name is required.");

    const idempotencyKey = saleId || newId();
    const result = await api.createSale({
        customer,
        items: items.map((item) => ({
            productId: item.productId,
            quantity: Number(item.quantity),
            rate: item.rate === undefined || item.rate === null || item.rate === "" ? undefined : Number(item.rate),
            discount: Number(item.discount || 0),
            gstRate: item.gstRate === undefined || item.gstRate === null || item.gstRate === "" ? undefined : Number(item.gstRate)
        })),
        idempotencyKey,
        paymentMethod,
        amountReceived: Number(amountReceived || 0),
        invoiceDiscount: Number(invoiceDiscount || 0),
        taxType,
        billDate,
        notes,
        quotationId
    });

    let savedSale = result.sale || result;
    const resolvedId = result.saleId || result.id || savedSale.id;
    if (result.duplicate && resolvedId && !Array.isArray(savedSale.items)) {
        savedSale = await api.getSale(resolvedId);
    }
    savedSale = { ...savedSale, id: savedSale.id || resolvedId };
    if (!savedSale.invoiceNumber) {
        throw new Error("The sale was saved, but its invoice could not be loaded. Open Invoices to view it.");
    }
    return {
        saleId: resolvedId || savedSale.id,
        invoiceNumber: result.invoiceNumber || savedSale.invoiceNumber,
        duplicate: Boolean(result.duplicate),
        customerDirectoryConflict: result.customerDirectoryConflict === true,
        sale: savedSale
    };
}

export async function listSales({ max = 500 } = {}) {
    return api.listSales(max);
}

export async function getSale(saleId) {
    return api.getSale(saleId);
}

export async function cancelSale(saleId, reason) {
    assert(String(reason || "").trim(), "A cancellation reason is required.");
    return api.cancelSale(saleId, String(reason).trim());
}

export async function saveQuotation({ quotationId = null, customer = {}, items, notes = "", validUntil = "", status = "draft" }) {
    assert(Array.isArray(items) && items.length > 0, "Add at least one product to the quotation.");
    assert(String(customer.name || "").trim(), "Customer name is required.");

    const body = {
        customer,
        items: items.map((item) => ({
            productId: item.productId,
            quantity: Number(item.quantity),
            discount: Number(item.discount || 0),
            rate: item.rate === undefined || item.rate === null || item.rate === "" ? undefined : Number(item.rate),
            gstRate: item.gstRate === undefined || item.gstRate === null || item.gstRate === "" ? undefined : Number(item.gstRate)
        })),
        notes,
        validUntil,
        status
    };

    const result = quotationId
        ? await api.updateQuotation(quotationId, body)
        : await api.createQuotation(body);
    return result.id;
}

export async function listQuotations(max = 300) {
    return api.listQuotations(max);
}

export async function getQuotation(quotationId) {
    return api.getQuotation(quotationId);
}

export async function updateQuotationStatus(quotationId, status) {
    return api.updateQuotationStatus(quotationId, status);
}

export async function cancelQuotation(quotationId, reason) {
    assert(String(reason || "").trim(), "A cancellation reason is required.");
    return api.cancelQuotation(quotationId, String(reason).trim());
}

export async function listWorkers({ includeInactive = false, max = 500 } = {}) {
    return api.listWorkers({ includeInactive, max });
}

export async function createWorker(input) {
    const result = await api.createWorker(input);
    return result.id;
}

export async function updateWorker(workerId, input) {
    return api.updateWorker(workerId, input);
}

export async function setWorkerActive(workerId, active) {
    return active ? api.restoreWorker(workerId) : api.archiveWorker(workerId);
}

export async function listAttendance({ date = "", month = "", max = 1000 } = {}) {
    return api.listAttendance({ date, month, max });
}

export async function saveAttendance(date, entries) {
    assert(/^\d{4}-\d{2}-\d{2}$/.test(date), "Choose a valid attendance date.");
    assert(Array.isArray(entries) && entries.length > 0, "Choose attendance for at least one worker.");
    const result = await api.saveAttendance({ date, entries });
    return Number(result.saved || entries.length);
}

export async function listStockHistory({ productId = "", max = 500 } = {}) {
    const result = await api.stockHistoryReport({ productId });
    return Array.isArray(result.rows) ? result.rows.slice(0, max) : [];
}

export async function getSalesReport({ from = "", to = "" } = {}) {
    return api.salesReport({ from, to });
}

export async function getPaymentsReport({ from = "", to = "" } = {}) {
    return api.paymentsReport({ from, to });
}

export async function getInventoryReport() {
    return api.inventoryReport();
}

export async function getAttendanceReport(month = "") {
    return api.attendanceReport(month);
}

export async function getStockHistoryReport({ productId = "", from = "", to = "" } = {}) {
    return api.stockHistoryReport({ productId, from, to });
}

export async function listNotifications(max = 300) {
    return api.listNotifications(max);
}

export async function markNotificationRead(notificationId, read = true) {
    return read ? api.markNotificationRead(notificationId) : api.markNotificationUnread(notificationId);
}

export async function markAllNotificationsRead() {
    const result = await api.markAllNotificationsRead();
    return Number(result.updated || 0);
}

export async function deleteNotification(notificationId) {
    return api.deleteNotification(notificationId);
}

export async function syncLowStockNotifications() {
    return api.syncNotifications();
}

export async function loadDashboardData() {
    const summary = await api.dashboardSummary();
    const totals = summary.totals || {};
    return {
        products: summary.products || [],
        workers: summary.workers || [],
        sales: summary.sales || [],
        attendance: summary.attendance || [],
        stockHistory: summary.stockHistory || [],
        todaysSales: summary.todaysSales || [],
        monthSales: summary.monthSales || [],
        pending: summary.pending || [],
        stockValue: Number(totals.stockValue || 0),
        retailValue: Number(totals.retailValue || 0),
        lowStock: summary.lowStock || [],
        attendanceCounts: summary.attendanceCounts || { present: 0, absent: 0, halfDay: 0 },
        trend: summary.trend || [],
        totals: {
            products: Number(totals.products || 0),
            workers: Number(totals.workers || 0),
            todaySales: Number(totals.todaySales || 0),
            todaySaleCount: Number(totals.todaySaleCount || 0),
            monthSales: Number(totals.monthSales || 0),
            monthSaleCount: Number(totals.monthSaleCount || 0),
            pendingAmount: Number(totals.pendingAmount || 0),
            pendingCount: Number(totals.pendingCount || 0),
            stockValue: Number(totals.stockValue || 0),
            retailValue: Number(totals.retailValue || 0),
            lowStockCount: Number(totals.lowStockCount || 0)
        }
    };
}

export function firestoreErrorMessage(error) {
    return apiErrorMessage(error);
}
