// ============================================================
// Shared application shell: sidebar, top bar, responsive drawer
// ============================================================

import { getSession, logout } from "./auth.js";
import { getSettings } from "./data.js";
import { escapeHtml, initials, setPageTitle } from "./ui.js";

const NAV_ITEMS = [
    { key: "dashboard", label: "Dashboard", href: "dashboard.html", icon: "fa-chart-pie" },
    { key: "inventory", label: "Inventory", href: "stock.html", icon: "fa-boxes-stacked" },
    { key: "billing", label: "Billing", href: "billing.html", icon: "fa-file-invoice-dollar" },
    { key: "customers", label: "Customers", href: "customers.html", icon: "fa-address-book" },
    { key: "invoices", label: "Invoices", href: "invoice.html", icon: "fa-file-lines" },
    { key: "quotations", label: "Quotations", href: "quotation.html", icon: "fa-file-signature" },
    { key: "workers", label: "Workers", href: "workers.html", icon: "fa-users" },
    { key: "reports", label: "Reports", href: "reports.html", icon: "fa-chart-line" },
    { key: "notifications", label: "Notifications", href: "notifications.html", icon: "fa-bell" },
    { key: "settings", label: "Settings", href: "admin-settings.html", icon: "fa-gear" }
];

function navMarkup(active) {
    return NAV_ITEMS.map((item) => `
        <a class="nav-link ${item.key === active ? "active" : ""}" href="${item.href}" ${item.key === active ? 'aria-current="page"' : ""}>
            <span class="nav-icon"><i class="fa-solid ${item.icon}"></i></span>
            <span class="nav-label">${escapeHtml(item.label)}</span>
        </a>
    `).join("");
}

export function renderShell({ active, title, subtitle = "", actions = "" }) {
    const session = getSession();
    const ownerName = session?.owner?.name || "Shop Owner";
    const email = session?.user?.email || "";
    const collapsed = localStorage.getItem("ge-sidebar-collapsed") === "1";

    document.body.insertAdjacentHTML("afterbegin", `
        <div class="app-shell ${collapsed ? "sidebar-collapsed" : ""}" id="app-shell">
            <div class="sidebar-overlay" id="sidebar-overlay"></div>
            <aside class="sidebar" id="sidebar" aria-label="Main navigation">
                <div class="sidebar-brand">
                    <div class="brand-mark">GE</div>
                    <div class="brand-copy">
                        <strong id="sidebar-shop-name">Geeta Enterprises</strong>
                        <span id="sidebar-tagline">Glass • Aluminium • Hardware</span>
                    </div>
                    <button type="button" class="sidebar-collapse" id="sidebar-collapse" aria-label="Collapse sidebar">
                        <i class="fa-solid fa-angles-left"></i>
                    </button>
                </div>

                <nav class="sidebar-nav">
                    <p class="nav-heading">Workspace</p>
                    ${navMarkup(active)}
                </nav>

                <div class="sidebar-bottom">
                    <button type="button" class="nav-link nav-logout" id="logout-button">
                        <span class="nav-icon"><i class="fa-solid fa-arrow-right-from-bracket"></i></span>
                        <span class="nav-label">Logout</span>
                    </button>
                    <div class="sidebar-user">
                        <div class="avatar">${escapeHtml(initials(ownerName))}</div>
                        <div class="sidebar-user-copy">
                            <strong>${escapeHtml(ownerName)}</strong>
                            <span>${escapeHtml(email)}</span>
                        </div>
                    </div>
                </div>
            </aside>

            <div class="app-main">
                <header class="topbar">
                    <button type="button" class="icon-button mobile-menu-button" id="mobile-menu-button" aria-label="Open navigation">
                        <i class="fa-solid fa-bars"></i>
                    </button>
                    <div class="topbar-title">
                        <h1>${escapeHtml(title)}</h1>
                        ${subtitle ? `<p>${escapeHtml(subtitle)}</p>` : ""}
                    </div>
                    <div class="topbar-actions">
                        ${actions}
                        <button type="button" class="icon-button topbar-logout" id="topbar-logout" aria-label="Logout" title="Logout">
                            <i class="fa-solid fa-arrow-right-from-bracket"></i>
                        </button>
                    </div>
                </header>

                <main class="page-content" id="page-content"></main>
            </div>
        </div>
        <div id="modal-root"></div>
        <div class="toast-root" id="toast-root" aria-live="polite"></div>
    `);

    document.documentElement.classList.remove("auth-pending");
    document.body.classList.remove("auth-pending");
    setPageTitle(title);
    bindShellEvents();
    loadBranding();

    return document.getElementById("page-content");
}

function bindShellEvents() {
    const shell = document.getElementById("app-shell");
    const overlay = document.getElementById("sidebar-overlay");
    const mobileButton = document.getElementById("mobile-menu-button");
    const collapseButton = document.getElementById("sidebar-collapse");

    const closeMobile = () => shell.classList.remove("sidebar-open");

    mobileButton?.addEventListener("click", () => shell.classList.toggle("sidebar-open"));
    overlay?.addEventListener("click", closeMobile);
    document.querySelectorAll(".nav-link").forEach((link) => {
        link.addEventListener("click", closeMobile);
    });

    collapseButton?.addEventListener("click", () => {
        shell.classList.toggle("sidebar-collapsed");
        localStorage.setItem("ge-sidebar-collapsed", shell.classList.contains("sidebar-collapsed") ? "1" : "0");
    });

    document.getElementById("logout-button")?.addEventListener("click", () => logout());
    document.getElementById("topbar-logout")?.addEventListener("click", () => logout());
}

async function loadBranding() {
    try {
        const settings = await getSettings();
        const name = settings.shopName || "Geeta Enterprises";
        const tagline = settings.tagline || "Glass • Aluminium • Hardware";
        const nameElement = document.getElementById("sidebar-shop-name");
        const taglineElement = document.getElementById("sidebar-tagline");
        if (nameElement) nameElement.textContent = name;
        if (taglineElement) taglineElement.textContent = tagline;
    } catch {
        // The default brand remains visible if settings cannot be loaded.
    }
}

export function pageHeader({ eyebrow = "", title, description = "", actions = "" }) {
    return `
        <div class="page-heading">
            <div>
                ${eyebrow ? `<p class="eyebrow">${escapeHtml(eyebrow)}</p>` : ""}
                <h2>${escapeHtml(title)}</h2>
                ${description ? `<p>${escapeHtml(description)}</p>` : ""}
            </div>
            ${actions ? `<div class="page-heading-actions">${actions}</div>` : ""}
        </div>
    `;
}

export function kpiCard({ label, value, icon, tone = "teal", note = "", id = "" }) {
    return `
        <article class="kpi-card kpi-${escapeHtml(tone)}">
            <div class="kpi-icon"><i class="fa-solid ${escapeHtml(icon)}"></i></div>
            <div class="kpi-copy">
                <span>${escapeHtml(label)}</span>
                <strong ${id ? `id="${escapeHtml(id)}"` : ""}>${escapeHtml(value)}</strong>
                ${note ? `<small>${escapeHtml(note)}</small>` : ""}
            </div>
        </article>
    `;
}
