// ============================================================
// Dashboard
// ============================================================

import { requireOwner } from "./auth.js";
import { renderShell, pageHeader, kpiCard } from "./layout.js";
import { loadDashboardData, firestoreErrorMessage } from "./data.js";
import {
    escapeHtml,
    money,
    formatDate,
    statusBadge,
    emptyState,
    loadingState,
    toast
} from "./ui.js";

const session = await requireOwner();
if (session) {
    const content = renderShell({
        active: "dashboard",
        title: "Dashboard",
        subtitle: "A live view of your shop's sales, stock and team.",
        actions: `
            <a class="btn btn-secondary" href="stock.html"><i class="fa-solid fa-plus"></i> Add product</a>
            <a class="btn btn-primary" href="billing.html"><i class="fa-solid fa-receipt"></i> New bill</a>
        `
    });

    content.innerHTML = loadingState("Loading your shop dashboard…");
    load();

    async function load() {
        try {
            const data = await loadDashboardData();
            render(data);
        } catch (error) {
            console.error(error);
            content.innerHTML = `
                <div class="alert alert-error" role="alert">
                    <i class="fa-solid fa-circle-exclamation"></i>
                    <div>
                        <strong>Dashboard could not load.</strong><br>
                        ${escapeHtml(firestoreErrorMessage(error))}
                    </div>
                </div>
            `;
        }
    }

    function render(data) {
        const { totals, lowStock, trend, sales, attendanceCounts, workers, stockHistory } = data;
        const maxTrend = Math.max(...trend.map((item) => item.total), 1);
        const recentSales = sales.slice(0, 5);
        const recentHistory = stockHistory.slice(0, 6);

        content.innerHTML = `
            ${pageHeader({
                eyebrow: new Intl.DateTimeFormat("en-IN", { weekday: "long", day: "numeric", month: "long", year: "numeric" }).format(new Date()),
                title: `Good ${greeting()}, ${session.owner.name || "Owner"}`,
                description: "Here is what is happening at Geeta Enterprises today.",
                actions: `<button class="btn btn-secondary" id="refresh-dashboard"><i class="fa-solid fa-rotate"></i> Refresh</button>`
            })}

            <section class="kpi-grid" aria-label="Business summary">
                ${kpiCard({ label: "Total products", value: String(totals.products), icon: "fa-boxes-stacked", tone: "teal", note: "Active inventory items" })}
                ${kpiCard({ label: "Stock value (cost)", value: money(data.stockValue), icon: "fa-indian-rupee-sign", tone: "blue", note: "Quantity × purchase price" })}
                ${kpiCard({ label: "Today's sales", value: money(totals.todaySales), icon: "fa-receipt", tone: "green", note: `${totals.todaySaleCount} invoice${totals.todaySaleCount === 1 ? "" : "s"} today` })}
                ${kpiCard({ label: "Pending payments", value: money(totals.pendingAmount), icon: "fa-clock", tone: "amber", note: `${totals.pendingCount} sale${totals.pendingCount === 1 ? "" : "s"} awaiting payment` })}
            </section>

            <section class="grid grid-2">
                <article class="card">
                    <div class="card-header">
                        <div>
                            <h2>Monthly sales trend</h2>
                            <p>Completed sales for the last six months</p>
                        </div>
                        <span class="badge badge-neutral">${money(totals.monthSales)} this month</span>
                    </div>
                    <div class="card-body">
                        ${trend.every((item) => item.total === 0) ? `
                            <div class="empty-chart">No completed sales yet. Create your first bill to see the trend.</div>
                        ` : `
                            <div class="bar-chart" role="img" aria-label="Monthly sales trend">
                                ${trend.map((item) => `
                                    <div class="bar-column">
                                        <span class="bar-value">${escapeHtml(shortMoney(item.total))}</span>
                                        <div class="bar" style="height:${Math.max(4, (item.total / maxTrend) * 100)}%"></div>
                                        <span>${escapeHtml(item.label)}</span>
                                    </div>
                                `).join("")}
                            </div>
                        `}
                    </div>
                </article>

                <article class="card">
                    <div class="card-header">
                        <div>
                            <h2>Low stock attention</h2>
                            <p>Products at or below their minimum level</p>
                        </div>
                        <a class="btn btn-sm btn-secondary" href="stock.html">Open inventory</a>
                    </div>
                    <div class="card-body card-body-tight">
                        ${lowStock.length === 0 ? emptyState("fa-circle-check", "Stock levels look healthy", "No products are at or below their minimum stock level.") : `
                            <div class="table-wrap">
                                <table>
                                    <thead><tr><th>Product</th><th>Available</th><th>Minimum</th><th>Status</th></tr></thead>
                                    <tbody>
                                        ${lowStock.slice(0, 5).map((product) => `
                                            <tr>
                                                <td><div class="table-stack"><strong>${escapeHtml(product.name)}</strong><span>${escapeHtml(product.category)}</span></div></td>
                                                <td class="table-number">${escapeHtml(String(product.quantity))} ${escapeHtml(product.unit || "")}</td>
                                                <td class="table-number">${escapeHtml(String(product.minimumStock))}</td>
                                                <td>${statusBadge(Number(product.quantity) <= 0 ? "Out of stock" : "Low stock")}</td>
                                            </tr>
                                        `).join("")}
                                    </tbody>
                                </table>
                            </div>
                        `}
                    </div>
                </article>
            </section>

            <section class="grid grid-2 section-gap">
                <article class="card">
                    <div class="card-header">
                        <div>
                            <h2>Recent invoices</h2>
                            <p>Latest completed sales</p>
                        </div>
                        <a class="btn btn-sm btn-secondary" href="invoice.html">View all</a>
                    </div>
                    <div class="card-body card-body-tight">
                        ${recentSales.length === 0 ? emptyState("fa-file-invoice", "No invoices yet", "Your first saved bill will appear here.") : `
                            <div class="table-wrap">
                                <table>
                                    <thead><tr><th>Invoice</th><th>Customer</th><th>Date</th><th>Total</th><th>Payment</th></tr></thead>
                                    <tbody>
                                        ${recentSales.map((sale) => `
                                            <tr>
                                                <td><a href="invoice.html?id=${encodeURIComponent(sale.id)}"><strong>${escapeHtml(sale.invoiceNumber || "—")}</strong></a></td>
                                                <td>${escapeHtml(sale.customer?.name || "—")}</td>
                                                <td class="nowrap">${formatDate(sale.billDate)}</td>
                                                <td class="table-total">${money(sale.grandTotal)}</td>
                                                <td>${statusBadge(sale.paymentStatus || "pending")}</td>
                                            </tr>
                                        `).join("")}
                                    </tbody>
                                </table>
                            </div>
                        `}
                    </div>
                </article>

                <article class="card">
                    <div class="card-header">
                        <div>
                            <h2>Today at a glance</h2>
                            <p>Attendance and stock activity</p>
                        </div>
                        <a class="btn btn-sm btn-secondary" href="workers.html">Workers</a>
                    </div>
                    <div class="card-body">
                        <div class="mini-stat">
                            <div><span>Active workers</span><strong>${escapeHtml(String(workers.length))}</strong></div>
                            <div><span>Present today</span><strong class="text-success">${escapeHtml(String(attendanceCounts.present))}</strong></div>
                            <div><span>Absent today</span><strong class="text-danger">${escapeHtml(String(attendanceCounts.absent))}</strong></div>
                            <div><span>Half-day today</span><strong class="text-warning">${escapeHtml(String(attendanceCounts.halfDay))}</strong></div>
                        </div>
                        <div class="divider"></div>
                        <div class="flex-between mb-12">
                            <strong style="font-size:12px;">Recent stock movements</strong>
                            <a href="stock.html#history" class="text-muted" style="font-size:10px;">View history</a>
                        </div>
                        ${recentHistory.length === 0 ? `
                            <p class="text-muted" style="font-size:11px;margin:0;">No stock movements recorded yet.</p>
                        ` : `
                            <div class="summary-list">
                                ${recentHistory.map((record) => `
                                    <div class="summary-row">
                                        <span>${escapeHtml(record.productName)} <small>(${escapeHtml(record.type || "change")})</small></span>
                                        <strong class="${Number(record.quantityChange) < 0 ? "text-danger" : "text-success"}">${Number(record.quantityChange) > 0 ? "+" : ""}${escapeHtml(String(record.quantityChange))}</strong>
                                    </div>
                                `).join("")}
                            </div>
                        `}
                    </div>
                </article>
            </section>

            <section class="card section-gap">
                <div class="card-header">
                    <div>
                        <h2>Inventory value</h2>
                        <p>How the current stock is valued</p>
                    </div>
                    <span class="badge badge-info">Cost basis</span>
                </div>
                <div class="card-body">
                    <div class="report-summary" style="margin:0;">
                        <div class="report-stat"><span>Products</span><strong>${escapeHtml(String(totals.products))}</strong></div>
                        <div class="report-stat"><span>Stock value at cost</span><strong>${money(data.stockValue)}</strong></div>
                        <div class="report-stat"><span>Stock value at retail</span><strong>${money(data.retailValue)}</strong></div>
                        <div class="report-stat"><span>Low-stock items</span><strong class="${lowStock.length ? "text-warning" : "text-success"}">${escapeHtml(String(lowStock.length))}</strong></div>
                    </div>
                </div>
            </section>
        `;

        document.getElementById("refresh-dashboard")?.addEventListener("click", () => {
            content.innerHTML = loadingState("Refreshing dashboard…");
            load();
        });
    }

    function greeting() {
        const hour = new Date().getHours();
        return hour < 12 ? "morning" : hour < 17 ? "afternoon" : "evening";
    }

    function shortMoney(value) {
        const amount = Number(value) || 0;
        if (amount >= 10000000) return `₹${(amount / 10000000).toFixed(1)}Cr`;
        if (amount >= 100000) return `₹${(amount / 100000).toFixed(1)}L`;
        if (amount >= 1000) return `₹${(amount / 1000).toFixed(0)}k`;
        return `₹${amount.toFixed(0)}`;
    }
}
