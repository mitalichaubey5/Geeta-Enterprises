// ============================================================
// Notifications centre
// ============================================================

import { requireOwner } from "./auth.js";
import { renderShell, pageHeader } from "./layout.js";
import {
    listNotifications,
    markNotificationRead,
    markAllNotificationsRead,
    deleteNotification,
    syncLowStockNotifications,
    firestoreErrorMessage
} from "./data.js";
import {
    escapeHtml,
    formatDateTime,
    confirmDialog,
    toast,
    setBusy,
    loadingState,
    emptyState
} from "./ui.js";

const session = await requireOwner();
if (session) {
    const content = renderShell({
        active: "notifications",
        title: "Notifications",
        subtitle: "Low-stock warnings and shop alerts in one place.",
        actions: `<button class="btn btn-secondary" id="refresh-notifications"><i class="fa-solid fa-rotate"></i> Refresh</button>`
    });

    let notifications = [];
    let filter = "all";
    let search = "";

    content.innerHTML = loadingState("Loading notifications…");
    refresh(true);

    async function refresh(syncStock = false) {
        try {
            if (syncStock) {
                const result = await syncLowStockNotifications();
                if (result.created || result.resolved) {
                    console.info(`Low-stock notification sync: ${result.created} created, ${result.resolved} resolved.`);
                }
            }
            notifications = await listNotifications(500);
            renderPage();
        } catch (error) {
            console.error(error);
            content.innerHTML = `
                <div class="alert alert-error" role="alert">
                    <i class="fa-solid fa-circle-exclamation"></i>
                    <div><strong>Notifications could not load.</strong><br>${escapeHtml(firestoreErrorMessage(error))}</div>
                </div>
            `;
        }
    }

    function filteredNotifications() {
        return notifications.filter((notification) => {
            if (filter === "unread" && notification.read) return false;
            if (filter === "read" && !notification.read) return false;
            if (!search) return true;
            const haystack = `${notification.title || ""} ${notification.message || ""} ${notification.type || ""}`.toLowerCase();
            return haystack.includes(search.toLowerCase());
        });
    }

    function renderPage() {
        const unread = notifications.filter((notification) => !notification.read).length;
        const lowStock = notifications.filter((notification) => notification.type === "low-stock" && !notification.read).length;

        content.innerHTML = `
            ${pageHeader({
                eyebrow: "Alerts",
                title: "Notifications",
                description: "Review stock warnings and keep the shop running smoothly.",
                actions: `
                    <button class="btn btn-secondary" id="sync-low-stock"><i class="fa-solid fa-arrows-rotate"></i> Check stock</button>
                    <button class="btn btn-primary" id="mark-all-read" ${unread === 0 ? "disabled" : ""}>
                        <i class="fa-solid fa-check-double"></i> Mark all read
                    </button>
                `
            })}

            <section class="kpi-grid">
                ${kpi("All notifications", String(notifications.length), "fa-bell", "teal", "Stored alerts")}
                ${kpi("Unread", String(unread), "fa-envelope", unread ? "amber" : "green", "Needs attention")}
                ${kpi("Unread low stock", String(lowStock), "fa-triangle-exclamation", lowStock ? "red" : "green", "Products to restock")}
                ${kpi("Read", String(notifications.length - unread), "fa-envelope-open", "blue", "Already reviewed")}
            </section>

            <section class="card">
                <div class="card-header">
                    <div><h2>Notification centre</h2><p id="notification-count">—</p></div>
                    <div class="toolbar-group">
                        <label for="notification-filter" class="sr-only">Filter notifications</label>
                        <select id="notification-filter">
                            <option value="all" ${filter === "all" ? "selected" : ""}>All</option>
                            <option value="unread" ${filter === "unread" ? "selected" : ""}>Unread</option>
                            <option value="read" ${filter === "read" ? "selected" : ""}>Read</option>
                        </select>
                    </div>
                </div>
                <div class="card-body">
                    <div class="search-box mb-16">
                        <i class="fa-solid fa-magnifying-glass"></i>
                        <input type="search" id="notification-search" placeholder="Search alerts" value="${escapeHtml(search)}">
                    </div>
                    <div id="notification-list"></div>
                </div>
            </section>
        `;

        bindEvents();
        renderList();
    }

    function bindEvents() {
        document.getElementById("refresh-notifications")?.addEventListener("click", async () => {
            content.innerHTML = loadingState("Refreshing notifications…");
            await refresh(true);
        });
        document.getElementById("sync-low-stock")?.addEventListener("click", async (event) => {
            setBusy(event.currentTarget, true, "Checking…");
            try {
                await syncLowStockNotifications();
                notifications = await listNotifications(500);
                toast("Stock alerts are up to date.");
                renderPage();
            } catch (error) {
                console.error(error);
                toast(firestoreErrorMessage(error), "error");
                setBusy(event.currentTarget, false);
            }
        });
        document.getElementById("mark-all-read")?.addEventListener("click", async (event) => {
            const button = event.currentTarget;
            setBusy(button, true, "Updating…");
            try {
                const count = await markAllNotificationsRead();
                notifications = await listNotifications(500);
                toast(count ? `${count} notification${count === 1 ? "" : "s"} marked read.` : "Everything is already read.");
                renderPage();
            } catch (error) {
                console.error(error);
                toast(firestoreErrorMessage(error), "error");
                setBusy(button, false);
            }
        });
        document.getElementById("notification-filter")?.addEventListener("change", (event) => {
            filter = event.target.value;
            renderList();
        });
        document.getElementById("notification-search")?.addEventListener("input", (event) => {
            search = event.target.value.trim();
            renderList();
        });
    }

    function renderList() {
        const container = document.getElementById("notification-list");
        if (!container) return;
        const rows = filteredNotifications();
        const count = document.getElementById("notification-count");
        if (count) count.textContent = `${rows.length} notification${rows.length === 1 ? "" : "s"} shown`;

        if (rows.length === 0) {
            container.innerHTML = emptyState(
                "fa-bell-slash",
                notifications.length ? "No matching notifications" : "No notifications yet",
                notifications.length
                    ? "Try a different search or filter."
                    : "Low-stock warnings will appear here when stock reaches the minimum level."
            );
            return;
        }

        container.innerHTML = rows.map((notification) => {
            const danger = notification.severity === "danger";
            const icon = notification.type === "low-stock"
                ? (danger ? "fa-circle-exclamation" : "fa-triangle-exclamation")
                : "fa-bell";
            return `
                <article class="notification-item ${notification.read ? "" : "unread"}">
                    <div class="notification-icon ${danger ? "danger" : ""}"><i class="fa-solid ${icon}"></i></div>
                    <div class="notification-copy">
                        <strong>${escapeHtml(notification.title || "Notification")}</strong>
                        <p>${escapeHtml(notification.message || "")}</p>
                        <small>${formatDateTime(notification.createdAt)}${notification.read ? " • Read" : " • Unread"}</small>
                    </div>
                    <div class="table-actions" style="align-self:center;">
                        ${notification.type === "low-stock" ? `<a class="btn btn-sm btn-secondary" href="stock.html" title="Open inventory"><i class="fa-solid fa-boxes-stacked"></i></a>` : ""}
                        <button class="btn btn-sm btn-secondary" data-toggle-read="${escapeHtml(notification.id)}" data-read="${notification.read ? "1" : "0"}" title="${notification.read ? "Mark unread" : "Mark read"}">
                            <i class="fa-solid ${notification.read ? "fa-envelope" : "fa-envelope-open"}"></i>
                        </button>
                        <button class="btn btn-sm btn-secondary" data-delete-notification="${escapeHtml(notification.id)}" title="Delete notification">
                            <i class="fa-solid fa-trash"></i>
                        </button>
                    </div>
                </article>
            `;
        }).join("");

        container.querySelectorAll("[data-toggle-read]").forEach((button) => {
            button.addEventListener("click", async () => {
                button.disabled = true;
                try {
                    await markNotificationRead(button.dataset.toggleRead, button.dataset.read !== "1");
                    notifications = await listNotifications(500);
                    renderPage();
                } catch (error) {
                    console.error(error);
                    toast(firestoreErrorMessage(error), "error");
                    button.disabled = false;
                }
            });
        });

        container.querySelectorAll("[data-delete-notification]").forEach((button) => {
            button.addEventListener("click", async () => {
                const notification = notifications.find((item) => item.id === button.dataset.deleteNotification);
                if (!notification) return;
                const confirmed = await confirmDialog({
                    title: "Delete notification?",
                    message: `"${notification.title || "Notification"}" will be removed permanently. Shop records are not affected.`,
                    confirmText: "Delete",
                    danger: true
                });
                if (!confirmed) return;
                button.disabled = true;
                try {
                    await deleteNotification(notification.id);
                    notifications = notifications.filter((item) => item.id !== notification.id);
                    toast("Notification deleted.");
                    renderPage();
                } catch (error) {
                    console.error(error);
                    toast(firestoreErrorMessage(error), "error");
                    button.disabled = false;
                }
            });
        });
    }

    function kpi(label, value, icon, tone, note) {
        return `
            <article class="kpi-card kpi-${tone}">
                <div class="kpi-icon"><i class="fa-solid ${icon}"></i></div>
                <div class="kpi-copy"><span>${escapeHtml(label)}</span><strong>${escapeHtml(value)}</strong><small>${escapeHtml(note)}</small></div>
            </article>
        `;
    }
}
