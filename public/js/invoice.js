// ============================================================
// Invoice history, preview, print and cancellation
// ============================================================

import { requireOwner } from "./auth.js";
import { renderShell, pageHeader } from "./layout.js";
import {
    listSales,
    getSale,
    getSettings,
    cancelSale,
    firestoreErrorMessage
} from "./data.js";
import {
    escapeHtml,
    money,
    formatDate,
    formatDateTime,
    statusBadge,
    openModal,
    toast,
    loadingState,
    emptyState,
    pageParam,
    tableEmpty
} from "./ui.js";
import { printInvoice, whatsappInvoiceLink } from "./invoice-print.js";

const session = await requireOwner();
if (session) {
    const content = renderShell({
        active: "invoices",
        title: "Invoices",
        subtitle: "Search, preview, print and safely cancel saved invoices.",
        actions: `<a class="btn btn-primary" href="billing.html"><i class="fa-solid fa-plus"></i> New bill</a>`
    });

    let sales = [];
    let settings = null;
    let search = "";
    let statusFilter = "all";
    let fromDate = "";
    let toDate = "";
    let page = 1;
    const pageSize = 20;

    content.innerHTML = loadingState("Loading invoices…");
    initialise();

    async function initialise() {
        try {
            [sales, settings] = await Promise.all([
                listSales({ max: 500 }),
                getSettings()
            ]);
            renderPage();
            const requestedId = pageParam("id");
            if (requestedId) {
                const sale = sales.find((item) => item.id === requestedId) || await getSale(requestedId).catch(() => null);
                if (sale) showInvoice(sale);
            }
        } catch (error) {
            console.error(error);
            content.innerHTML = `
                <div class="alert alert-error">
                    <i class="fa-solid fa-circle-exclamation"></i>
                    <div><strong>Invoices could not load.</strong><br>${escapeHtml(firestoreErrorMessage(error))}</div>
                </div>
            `;
        }
    }

    function renderPage() {
        content.innerHTML = `
            ${pageHeader({
                eyebrow: "Sales records",
                title: "Invoice history",
                description: "Every saved invoice remains available for reprinting and audit.",
                actions: `<a class="btn btn-primary" href="billing.html"><i class="fa-solid fa-plus"></i> New bill</a>`
            })}

            <section class="kpi-grid">
                ${kpi("Invoices", String(sales.length), "fa-file-lines", "teal", "All saved invoices")}
                ${kpi("Completed value", money(sales.filter((sale) => sale.status !== "cancelled").reduce((sum, sale) => sum + Number(sale.grandTotal || 0), 0)), "fa-indian-rupee-sign", "blue", "Excluding cancellations")}
                ${kpi("Outstanding", money(sales.filter((sale) => sale.status !== "cancelled").reduce((sum, sale) => sum + Number(sale.balanceDue || 0), 0)), "fa-clock", "amber", "Balance to collect")}
                ${kpi("Cancelled", String(sales.filter((sale) => sale.status === "cancelled").length), "fa-ban", "red", "Stock restored")}
            </section>

            <section class="card">
                <div class="card-header">
                    <div><h2>All invoices</h2><p id="invoice-result-count">—</p></div>
                </div>
                <div class="card-body">
                    <div class="toolbar">
                        <div class="search-box">
                            <i class="fa-solid fa-magnifying-glass"></i>
                            <input type="search" id="invoice-search" placeholder="Invoice number, customer or phone" value="${escapeHtml(search)}">
                        </div>
                        <div class="toolbar-group">
                            <input type="date" id="invoice-from" value="${escapeHtml(fromDate)}" aria-label="From date">
                            <input type="date" id="invoice-to" value="${escapeHtml(toDate)}" aria-label="To date">
                            <select id="invoice-status" aria-label="Payment or sale status">
                                <option value="all" ${statusFilter === "all" ? "selected" : ""}>All statuses</option>
                                <option value="paid" ${statusFilter === "paid" ? "selected" : ""}>Paid</option>
                                <option value="partial" ${statusFilter === "partial" ? "selected" : ""}>Partially paid</option>
                                <option value="pending" ${statusFilter === "pending" ? "selected" : ""}>Pending</option>
                                <option value="cancelled" ${statusFilter === "cancelled" ? "selected" : ""}>Cancelled</option>
                            </select>
                        </div>
                    </div>
                    <div id="invoice-table"></div>
                    <div class="flex-between mt-16" id="invoice-pagination"></div>
                </div>
            </section>
        `;

        bindFilters();
        renderTable();
    }

    function filteredSales() {
        return sales.filter((sale) => {
            if (statusFilter !== "all" && (sale.status === "cancelled" ? "cancelled" : sale.paymentStatus) !== statusFilter) return false;
            const billTime = toTime(sale.billDate);
            if (fromDate && billTime < new Date(`${fromDate}T00:00:00`).getTime()) return false;
            if (toDate && billTime > new Date(`${toDate}T23:59:59.999`).getTime()) return false;
            if (!search) return true;
            const haystack = `${sale.invoiceNumber || ""} ${sale.customer?.name || ""} ${sale.customer?.phone || ""}`.toLowerCase();
            return haystack.includes(search.toLowerCase());
        });
    }

    function renderTable() {
        const filtered = filteredSales();
        const totalPages = Math.max(1, Math.ceil(filtered.length / pageSize));
        page = Math.min(page, totalPages);
        const pageRows = filtered.slice((page - 1) * pageSize, page * pageSize);
        const count = document.getElementById("invoice-result-count");
        if (count) count.textContent = `${filtered.length} invoice${filtered.length === 1 ? "" : "s"} found`;

        const container = document.getElementById("invoice-table");
        if (!container) return;

        if (pageRows.length === 0) {
            container.innerHTML = emptyState("fa-file-circle-question", "No invoices found", "Try a different search, date range or status.");
        } else {
            container.innerHTML = `
                <div class="table-wrap">
                    <table>
                        <thead>
                            <tr><th>Invoice</th><th>Customer</th><th>Date</th><th>Total</th><th>Paid</th><th>Balance</th><th>Status</th><th>Actions</th></tr>
                        </thead>
                        <tbody>
                            ${pageRows.map((sale) => `
                                <tr>
                                    <td><strong>${escapeHtml(sale.invoiceNumber || "—")}</strong></td>
                                    <td><div class="table-stack"><strong>${escapeHtml(sale.customer?.name || "—")}</strong><span>${escapeHtml(sale.customer?.phone || "")}</span></div></td>
                                    <td class="nowrap">${formatDate(sale.billDate)}</td>
                                    <td class="table-total">${money(sale.grandTotal)}</td>
                                    <td class="table-number">${money(sale.amountReceived)}</td>
                                    <td class="table-number">${money(sale.balanceDue)}</td>
                                    <td>${statusBadge(sale.status === "cancelled" ? "cancelled" : sale.paymentStatus)}</td>
                                    <td>
                                        <div class="table-actions">
                                            <button class="btn btn-sm btn-secondary" data-view="${escapeHtml(sale.id)}" title="View invoice"><i class="fa-solid fa-eye"></i></button>
                                            <button class="btn btn-sm btn-secondary" data-print="${escapeHtml(sale.id)}" title="Print invoice"><i class="fa-solid fa-print"></i></button>
                                            <button class="btn btn-sm btn-secondary" data-whatsapp="${escapeHtml(sale.id)}" title="Share on WhatsApp"><i class="fa-brands fa-whatsapp"></i></button>
                                        </div>
                                    </td>
                                </tr>
                            `).join("")}
                        </tbody>
                    </table>
                </div>
            `;
        }

        const pagination = document.getElementById("invoice-pagination");
        if (pagination) {
            pagination.innerHTML = `
                <span class="text-muted" style="font-size:10px;">Page ${page} of ${totalPages}</span>
                <div class="toolbar-group">
                    <button class="btn btn-sm btn-secondary" id="invoice-prev" ${page <= 1 ? "disabled" : ""}><i class="fa-solid fa-chevron-left"></i> Previous</button>
                    <button class="btn btn-sm btn-secondary" id="invoice-next" ${page >= totalPages ? "disabled" : ""}>Next <i class="fa-solid fa-chevron-right"></i></button>
                </div>
            `;
            document.getElementById("invoice-prev")?.addEventListener("click", () => { page -= 1; renderTable(); });
            document.getElementById("invoice-next")?.addEventListener("click", () => { page += 1; renderTable(); });
        }

        bindRowActions(pageRows);
    }

    function bindFilters() {
        document.getElementById("invoice-search")?.addEventListener("input", (event) => {
            search = event.target.value.trim();
            page = 1;
            renderTable();
        });
        document.getElementById("invoice-from")?.addEventListener("change", (event) => {
            fromDate = event.target.value;
            page = 1;
            renderTable();
        });
        document.getElementById("invoice-to")?.addEventListener("change", (event) => {
            toDate = event.target.value;
            page = 1;
            renderTable();
        });
        document.getElementById("invoice-status")?.addEventListener("change", (event) => {
            statusFilter = event.target.value;
            page = 1;
            renderTable();
        });
    }

    function bindRowActions(rows) {
        document.querySelectorAll("[data-view]").forEach((button) => {
            button.addEventListener("click", () => {
                const sale = sales.find((item) => item.id === button.dataset.view);
                if (sale) showInvoice(sale);
            });
        });
        document.querySelectorAll("[data-print]").forEach((button) => {
            button.addEventListener("click", () => {
                const sale = sales.find((item) => item.id === button.dataset.print);
                if (!sale) return;
                try {
                    printInvoice(sale, settings);
                } catch (error) {
                    toast(error.message, "error");
                }
            });
        });
        document.querySelectorAll("[data-whatsapp]").forEach((button) => {
            button.addEventListener("click", () => {
                const sale = sales.find((item) => item.id === button.dataset.whatsapp);
                if (sale) window.open(whatsappInvoiceLink(sale, settings), "_blank", "noopener");
            });
        });
    }

    function showInvoice(sale) {
        const items = sale.items || [];
        const itemDiscount = Number(sale.itemDiscountTotal ?? sale.discountTotal) || 0;
        const invoiceDiscount = Number(sale.invoiceDiscount) || 0;
        const taxType = sale.taxType === "inter" ? "inter" : "intra";
        const modal = openModal({
            title: `Invoice ${sale.invoiceNumber || ""}`,
            size: "lg",
            body: `
                <div class="flex-between mb-16">
                    <div>
                        <span class="text-muted" style="font-size:10px;">Customer</span>
                        <strong style="display:block;font-size:14px;">${escapeHtml(sale.customer?.name || "—")}</strong>
                        <span class="text-muted" style="font-size:10px;">${escapeHtml(sale.customer?.phone || "")}</span>
                    </div>
                    <div style="text-align:right;">
                        ${statusBadge(sale.status === "cancelled" ? "cancelled" : sale.paymentStatus)}
                        <span class="text-muted" style="display:block;font-size:10px;margin-top:4px;">${formatDateTime(sale.billDate)}</span>
                    </div>
                </div>
                <div class="table-wrap">
                    <table>
                        <thead><tr><th>Item</th><th>Qty</th><th>Rate</th><th>Discount</th><th>GST</th><th>Total</th></tr></thead>
                        <tbody>
                            ${items.length ? items.map((item) => `
                                <tr>
                                    <td><div class="table-stack"><strong>${escapeHtml(item.productName || "—")}</strong><span>${escapeHtml(item.unit || "")}</span></div></td>
                                    <td class="table-number">${escapeHtml(String(item.quantity))}</td>
                                    <td class="table-number">${money(item.rate)}</td>
                                    <td class="table-number">${money(item.discount)}</td>
                                    <td class="table-number">${escapeHtml(String(item.gstRate))}%</td>
                                    <td class="table-total">${money(item.total)}</td>
                                </tr>
                            `).join("") : tableEmpty(6, "No items")}
                        </tbody>
                    </table>
                </div>
                <div class="grid grid-2 mt-16">
                    <div class="summary-list">
                        <div class="summary-row"><span>Subtotal</span><strong>${money(sale.subtotal)}</strong></div>
                        <div class="summary-row"><span>Item discount</span><strong>${money(itemDiscount)}</strong></div>
                        <div class="summary-row"><span>Invoice discount</span><strong>${money(invoiceDiscount)}</strong></div>
                        <div class="summary-row"><span>Taxable amount</span><strong>${money(sale.taxableAmount)}</strong></div>
                        ${taxType === "inter"
                            ? `<div class="summary-row"><span>IGST</span><strong>${money(sale.igstAmount)}</strong></div>`
                            : `<div class="summary-row"><span>CGST</span><strong>${money(sale.cgstAmount)}</strong></div>
                               <div class="summary-row"><span>SGST</span><strong>${money(sale.sgstAmount)}</strong></div>`}
                        <div class="summary-row total"><span>Grand total</span><strong>${money(sale.grandTotal)}</strong></div>
                    </div>
                    <div class="summary-list">
                        <div class="summary-row"><span>Payment method</span><strong>${escapeHtml(sale.paymentMethod || "—")}</strong></div>
                        <div class="summary-row"><span>Received</span><strong>${money(sale.amountReceived)}</strong></div>
                        <div class="summary-row"><span>Balance due</span><strong>${money(sale.balanceDue)}</strong></div>
                        ${sale.notes ? `<div class="summary-row"><span>Notes</span><strong>${escapeHtml(sale.notes)}</strong></div>` : ""}
                    </div>
                </div>
                ${sale.status === "cancelled" ? `<div class="alert alert-warning mt-16"><i class="fa-solid fa-ban"></i><div>This invoice was cancelled${sale.cancellationReason ? `: ${escapeHtml(sale.cancellationReason)}` : "."} Stock was restored.</div></div>` : ""}
            `,
            footer: `
                <button type="button" class="btn btn-secondary" data-close>Close</button>
                ${sale.status !== "cancelled" ? `<button type="button" class="btn btn-danger" data-cancel-sale><i class="fa-solid fa-ban"></i> Cancel sale</button>` : ""}
                <button type="button" class="btn btn-secondary" data-whatsapp><i class="fa-brands fa-whatsapp"></i> WhatsApp</button>
                <button type="button" class="btn btn-primary" data-print><i class="fa-solid fa-print"></i> Print / Save PDF</button>
            `
        });

        modal.element.querySelector("[data-close]").addEventListener("click", modal.close);
        modal.element.querySelector("[data-print]").addEventListener("click", () => {
            try {
                printInvoice(sale, settings);
            } catch (error) {
                toast(error.message, "error");
            }
        });
        modal.element.querySelector("[data-whatsapp]").addEventListener("click", () => {
            window.open(whatsappInvoiceLink(sale, settings), "_blank", "noopener");
        });
        modal.element.querySelector("[data-cancel-sale]")?.addEventListener("click", () => {
            modal.close();
            openCancelDialog(sale);
        });
    }

    function openCancelDialog(sale) {
        const body = document.createElement("form");
        body.id = "cancel-sale-form";
        body.innerHTML = `
            <div class="alert alert-warning mb-16">
                <i class="fa-solid fa-triangle-exclamation"></i>
                <div>Cancelling invoice <strong>${escapeHtml(sale.invoiceNumber)}</strong> restores the sold quantities to stock. The invoice remains in history as cancelled.</div>
            </div>
            <div class="form-group">
                <label for="cancel-reason">Cancellation reason *</label>
                <textarea id="cancel-reason" name="reason" required placeholder="Why is this sale being cancelled?"></textarea>
            </div>
        `;
        const modal = openModal({
            title: "Cancel sale",
            body,
            footer: `
                <button type="button" class="btn btn-secondary" data-close>Keep sale</button>
                <button type="button" class="btn btn-danger" data-confirm>Cancel sale and restore stock</button>
            `,
            size: "sm"
        });
        modal.element.querySelector("[data-close]").addEventListener("click", modal.close);
        const confirmButton = modal.element.querySelector("[data-confirm]");
        confirmButton.addEventListener("click", async () => {
            const form = modal.element.querySelector("#cancel-sale-form");
            if (!form.reportValidity()) return;
            const reason = modal.element.querySelector("#cancel-reason").value;
            confirmButton.disabled = true;
            try {
                await cancelSale(sale.id, reason);
                modal.close();
                toast("Sale cancelled and stock restored.");
                sales = await listSales({ max: 500 });
                renderPage();
            } catch (error) {
                console.error(error);
                toast(firestoreErrorMessage(error), "error");
                confirmButton.disabled = false;
            }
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

    function toTime(value) {
        if (!value) return 0;
        if (typeof value.toDate === "function") return value.toDate().getTime();
        if (typeof value.seconds === "number") return value.seconds * 1000;
        return new Date(value).getTime() || 0;
    }
}
