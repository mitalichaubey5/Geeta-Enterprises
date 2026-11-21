// ============================================================
// Shared UI helpers, formatting, feedback and dialogs
// ============================================================

export const qs = (selector, root = document) => root.querySelector(selector);
export const qsa = (selector, root = document) => Array.from(root.querySelectorAll(selector));

export function escapeHtml(value) {
    return String(value ?? "")
        .replaceAll("&", "&amp;")
        .replaceAll("<", "&lt;")
        .replaceAll(">", "&gt;")
        .replaceAll('"', "&quot;")
        .replaceAll("'", "&#039;");
}

export function money(value) {
    const number = Number(value) || 0;
    return new Intl.NumberFormat("en-IN", {
        style: "currency",
        currency: "INR",
        minimumFractionDigits: 2,
        maximumFractionDigits: 2
    }).format(number);
}

export function number(value) {
    return new Intl.NumberFormat("en-IN", {
        maximumFractionDigits: 2
    }).format(Number(value) || 0);
}

export function round2(value) {
    return Math.round((Number(value) + Number.EPSILON) * 100) / 100;
}

export function todayISO() {
    const now = new Date();
    const offset = now.getTimezoneOffset() * 60000;
    return new Date(now.getTime() - offset).toISOString().slice(0, 10);
}

export function monthStartISO(date = new Date()) {
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-01`;
}

export function toDate(value) {
    if (!value) return null;
    if (typeof value.toDate === "function") return value.toDate();
    if (value instanceof Date) return value;
    if (typeof value.seconds === "number") return new Date(value.seconds * 1000);
    const parsed = new Date(value);
    return Number.isNaN(parsed.getTime()) ? null : parsed;
}

export function formatDate(value) {
    const date = toDate(value);
    if (!date) return "—";
    return new Intl.DateTimeFormat("en-IN", {
        day: "2-digit",
        month: "short",
        year: "numeric"
    }).format(date);
}

export function formatDateTime(value) {
    const date = toDate(value);
    if (!date) return "—";
    return new Intl.DateTimeFormat("en-IN", {
        day: "2-digit",
        month: "short",
        year: "numeric",
        hour: "2-digit",
        minute: "2-digit"
    }).format(date);
}

export function dateInputValue(value) {
    const date = toDate(value);
    if (!date) return "";
    const offset = date.getTimezoneOffset() * 60000;
    return new Date(date.getTime() - offset).toISOString().slice(0, 10);
}

export function debounce(fn, delay = 250) {
    let timer;
    return (...args) => {
        window.clearTimeout(timer);
        timer = window.setTimeout(() => fn(...args), delay);
    };
}

export function initials(name) {
    return String(name || "GE")
        .trim()
        .split(/\s+/)
        .slice(0, 2)
        .map((part) => part.charAt(0).toUpperCase())
        .join("");
}

export function normalisePhone(value) {
    return String(value || "").replace(/[^\d+]/g, "");
}

export function isValidPhone(value) {
    const phone = normalisePhone(value);
    return /^\+?\d{10,15}$/.test(phone);
}

export function isValidGstin(value) {
    if (!value) return true;
    return /^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/i.test(value.trim());
}

export function statusBadge(status) {
    const key = String(status || "").toLowerCase().replace(/\s+/g, "-");
    return `<span class="badge badge-${escapeHtml(key)}">${escapeHtml(status || "—")}</span>`;
}

export function ensureToastRoot() {
    let root = document.getElementById("toast-root");
    if (!root) {
        root = document.createElement("div");
        root.id = "toast-root";
        root.className = "toast-root";
        root.setAttribute("aria-live", "polite");
        document.body.appendChild(root);
    }
    return root;
}

export function toast(message, type = "success", duration = 4200) {
    const root = ensureToastRoot();
    const element = document.createElement("div");
    element.className = `toast toast-${type}`;
    element.innerHTML = `
        <i class="fa-solid ${type === "error" ? "fa-circle-exclamation" : type === "warning" ? "fa-triangle-exclamation" : "fa-circle-check"}"></i>
        <span>${escapeHtml(message)}</span>
        <button type="button" class="toast-close" aria-label="Dismiss notification"><i class="fa-solid fa-xmark"></i></button>
    `;
    root.appendChild(element);

    const remove = () => {
        element.classList.add("toast-out");
        window.setTimeout(() => element.remove(), 180);
    };
    element.querySelector(".toast-close").addEventListener("click", remove);
    window.setTimeout(remove, duration);
}

export function setBusy(button, busy, busyText = "Please wait…") {
    if (!button) return;
    if (busy) {
        button.dataset.originalText = button.innerHTML;
        button.disabled = true;
        button.innerHTML = `<i class="fa-solid fa-circle-notch fa-spin"></i> ${escapeHtml(busyText)}`;
    } else {
        button.disabled = false;
        if (button.dataset.originalText) {
            button.innerHTML = button.dataset.originalText;
            delete button.dataset.originalText;
        }
    }
}

export function openModal({ title, body, footer = "", size = "md", onClose = null }) {
    const root = document.getElementById("modal-root") || (() => {
        const el = document.createElement("div");
        el.id = "modal-root";
        document.body.appendChild(el);
        return el;
    })();

    const previousFocus = document.activeElement;
    const wrapper = document.createElement("div");
    wrapper.className = "modal-backdrop";
    wrapper.innerHTML = `
        <div class="modal modal-${escapeHtml(size)}" role="dialog" aria-modal="true" aria-labelledby="modal-title">
            <div class="modal-header">
                <h2 id="modal-title">${escapeHtml(title)}</h2>
                <button type="button" class="icon-button modal-close" aria-label="Close dialog">
                    <i class="fa-solid fa-xmark"></i>
                </button>
            </div>
            <div class="modal-body"></div>
            ${footer ? `<div class="modal-footer">${footer}</div>` : ""}
        </div>
    `;

    const bodyElement = wrapper.querySelector(".modal-body");
    if (body instanceof Node) {
        bodyElement.appendChild(body);
    } else {
        bodyElement.innerHTML = body;
    }

    const close = () => {
        if (!wrapper.isConnected) return;
        wrapper.remove();
        document.body.classList.remove("modal-open");
        if (typeof onClose === "function") onClose();
        if (previousFocus && previousFocus.focus) previousFocus.focus();
    };

    wrapper.addEventListener("click", (event) => {
        if (event.target === wrapper) close();
    });
    wrapper.querySelector(".modal-close").addEventListener("click", close);
    document.addEventListener("keydown", function onKey(event) {
        if (event.key === "Escape") {
            document.removeEventListener("keydown", onKey);
            close();
        }
    });

    root.appendChild(wrapper);
    document.body.classList.add("modal-open");
    window.setTimeout(() => {
        const focusTarget = wrapper.querySelector("input, select, textarea, button");
        if (focusTarget) focusTarget.focus();
    }, 30);

    return { element: wrapper, close };
}

export function confirmDialog({
    title = "Please confirm",
    message,
    confirmText = "Confirm",
    cancelText = "Cancel",
    danger = false
}) {
    return new Promise((resolve) => {
        let settled = false;
        const finish = (value) => {
            if (settled) return;
            settled = true;
            resolve(value);
            modal.close();
        };

        const footer = `
            <button type="button" class="btn btn-secondary" data-cancel>${escapeHtml(cancelText)}</button>
            <button type="button" class="btn ${danger ? "btn-danger" : "btn-primary"}" data-confirm>${escapeHtml(confirmText)}</button>
        `;

        const modal = openModal({
            title,
            body: `<p class="confirm-message">${escapeHtml(message)}</p>`,
            footer,
            size: "sm",
            onClose: () => finish(false)
        });

        modal.element.querySelector("[data-cancel]").addEventListener("click", () => finish(false));
        modal.element.querySelector("[data-confirm]").addEventListener("click", () => finish(true));
    });
}

export function emptyState(icon, title, message, action = "") {
    return `
        <div class="empty-state">
            <div class="empty-icon"><i class="fa-solid ${escapeHtml(icon)}"></i></div>
            <h3>${escapeHtml(title)}</h3>
            <p>${escapeHtml(message)}</p>
            ${action}
        </div>
    `;
}

export function loadingState(label = "Loading…") {
    return `
        <div class="loading-state" role="status">
            <span class="spinner"></span>
            <span>${escapeHtml(label)}</span>
        </div>
    `;
}

export function tableEmpty(colspan, message) {
    return `<tr><td colspan="${Number(colspan)}" class="table-empty">${escapeHtml(message)}</td></tr>`;
}

export function csvDownload(filename, rows) {
    const content = rows
        .map((row) => row.map((cell) => `"${String(cell ?? "").replaceAll('"', '""')}"`).join(","))
        .join("\r\n");
    const blob = new Blob(["\uFEFF" + content], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = filename;
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
}

export function pageParam(name) {
    return new URLSearchParams(window.location.search).get(name);
}

export function setPageTitle(title) {
    document.title = `${title} | Geeta Enterprises`;
}
