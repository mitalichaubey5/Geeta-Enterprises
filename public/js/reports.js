// ============================================================
// Reports
// ============================================================

import { requireOwner } from "./auth.js";
import { renderShell, pageHeader } from "./layout.js";
import {
    listProducts,
    listWorkers,
    listAttendance,
    getSalesReport,
    getStockHistoryReport,
    firestoreErrorMessage
} from "./data.js";
import {
    escapeHtml,
    money,
    round2,
    formatDate,
    todayISO,
    monthStartISO,
    statusBadge,
    loadingState,
    emptyState,
    tableEmpty,
    csvDownload,
    setBusy,
    toast,
    toDate as parseDateValue
} from "./ui.js";

const session = await requireOwner();
if (session) {
    const content = renderShell({
        active: "reports",
        title: "Reports",
        subtitle: "Sales, inventory, payments, attendance and stock movement reports.",
        actions: `<button class="btn btn-secondary" id="print-report"><i class="fa-solid fa-print"></i> Print report</button>`
    });

    let products = [];
    let sales = [];
    let workers = [];
    let attendance = [];
    let history = [];
    let fromDate = monthStartISO();
    let toDate = todayISO();
    let tab = "sales";

    content.innerHTML = loadingState("Loading reports…");
    initialise();

    async function initialise() {
        try {
            [products, workers, attendance] = await Promise.all([
                listProducts({ includeInactive: true, max: 500 }),
                listWorkers({ includeInactive: true, max: 300 }),
                listAttendance({ max: 3000 })
            ]);
            await loadRangeData();
            renderPage();
        } catch (error) {
            console.error(error);
            content.innerHTML = `
                <div class="alert alert-error">
                    <i class="fa-solid fa-circle-exclamation"></i>
                    <div><strong>Reports could not load.</strong><br>${escapeHtml(firestoreErrorMessage(error))}</div>
                </div>
            `;
        }
    }

    async function loadRangeData() {
        const [salesResult, historyResult] = await Promise.all([
            getSalesReport({ from: fromDate, to: toDate }),
            getStockHistoryReport({ from: fromDate, to: toDate })
        ]);
        sales = Array.isArray(salesResult.rows) ? salesResult.rows : [];
        history = Array.isArray(historyResult.rows) ? historyResult.rows : [];
    }

    function renderPage() {
        content.innerHTML = `
            ${pageHeader({
                eyebrow: "Business intelligence",
                title: "Reports",
                description: "Choose a date range and review the records behind each number.",
                actions: `<button class="btn btn-secondary" id="print-report-top"><i class="fa-solid fa-print"></i> Print</button>`
            })}

            <section class="card mb-16">
                <div class="card-body">
                    <div class="toolbar" style="margin:0;">
                        <div class="toolbar-group">
                            <div class="form-group">
                                <label for="report-from">From date</label>
                                <input type="date" id="report-from" value="${escapeHtml(fromDate)}">
                            </div>
                            <div class="form-group">
                                <label for="report-to">To date</label>
                                <input type="date" id="report-to" value="${escapeHtml(toDate)}">
                            </div>
                            <button class="btn btn-secondary" id="report-apply"><i class="fa-solid fa-filter"></i> Apply</button>
                        </div>
                        <button class="btn btn-secondary" id="report-export"><i class="fa-solid fa-download"></i> Export CSV</button>
                    </div>
                </div>
            </section>

            <div class="tabs mb-16" role="tablist" aria-label="Report type">
                ${[
                    ["sales", "Sales", "fa-chart-line"],
                    ["inventory", "Inventory", "fa-boxes-stacked"],
                    ["low-stock", "Low stock", "fa-triangle-exclamation"],
                    ["pending", "Pending payments", "fa-clock"],
                    ["attendance", "Attendance", "fa-user-check"],
                    ["stock-history", "Stock movements", "fa-clock-rotate-left"]
                ].map(([key, label, icon]) => `
                    <button type="button" class="tab-button ${tab === key ? "active" : ""}" data-report-tab="${key}" role="tab" aria-selected="${tab === key}">
                        <i class="fa-solid ${icon}"></i> ${label}
                    </button>
                `).join("")}
            </div>

            <section id="report-content"></section>
        `;

        document.getElementById("print-report")?.addEventListener("click", () => window.print());
        document.getElementById("print-report-top")?.addEventListener("click", () => window.print());
        document.getElementById("report-apply")?.addEventListener("click", async (event) => {
            const button = event.currentTarget;
            fromDate = document.getElementById("report-from").value || monthStartISO();
            toDate = document.getElementById("report-to").value || todayISO();
            if (fromDate > toDate) {
                [fromDate, toDate] = [toDate, fromDate];
            }

            setBusy(button, true, "Applying…");
            try {
                await loadRangeData();
                renderPage();
            } catch (error) {
                console.error(error);
                setBusy(button, false);
                toast(firestoreErrorMessage(error), "error");
            }
        });
        document.getElementById("report-export")?.addEventListener("click", exportReport);
        document.querySelectorAll("[data-report-tab]").forEach((button) => {
            button.addEventListener("click", () => {
                tab = button.dataset.reportTab;
                document.querySelectorAll("[data-report-tab]").forEach((item) => {
                    item.classList.toggle("active", item.dataset.reportTab === tab);
                    item.setAttribute("aria-selected", item.dataset.reportTab === tab);
                });
                renderTab();
            });
        });

        renderTab();
    }

    function renderTab() {
        const container = document.getElementById("report-content");
        if (!container) return;
        if (tab === "sales") container.innerHTML = salesReport();
        if (tab === "inventory") container.innerHTML = inventoryReport();
        if (tab === "low-stock") container.innerHTML = lowStockReport();
        if (tab === "pending") container.innerHTML = pendingReport();
        if (tab === "attendance") container.innerHTML = attendanceReport();
        if (tab === "stock-history") container.innerHTML = stockHistoryReport();
    }

    function rangeSales() {
        const start = new Date(`${fromDate}T00:00:00`).getTime();
        const end = new Date(`${toDate}T23:59:59.999`).getTime();
        return sales.filter((sale) => {
            if (sale.status === "cancelled") return false;
            const time = timeOf(sale.billDate);
            return time >= start && time <= end;
        });
    }

    function rangeAttendance() {
        return attendance.filter((record) => record.date >= fromDate && record.date <= toDate);
    }

    function rangeHistory() {
        const start = new Date(`${fromDate}T00:00:00`).getTime();
        const end = new Date(`${toDate}T23:59:59.999`).getTime();
        return history.filter((record) => {
            const time = timeOf(record.createdAt);
            return time >= start && time <= end;
        });
    }

    function salesReport() {
        const rows = rangeSales();
        const total = rows.reduce((sum, sale) => sum + Number(sale.grandTotal || 0), 0);
        const gst = rows.reduce((sum, sale) => sum + Number(sale.gstTotal || 0), 0);
        const pending = rows.reduce((sum, sale) => sum + Number(sale.balanceDue || 0), 0);
        const daily = new Map();
        const byProduct = new Map();

        rows.forEach((sale) => {
            const key = dateKey(sale.billDate);
            if (!daily.has(key)) daily.set(key, { count: 0, total: 0, gst: 0 });
            const day = daily.get(key);
            day.count += 1;
            day.total += Number(sale.grandTotal || 0);
            day.gst += Number(sale.gstTotal || 0);

            (sale.items || []).forEach((item) => {
                if (!byProduct.has(item.productId)) {
                    byProduct.set(item.productId, { name: item.productName, quantity: 0, total: 0, gst: 0 });
                }
                const product = byProduct.get(item.productId);
                product.quantity += Number(item.quantity || 0);
                product.total += Number(item.total || 0);
                product.gst += Number(item.gstAmount || 0);
            });
        });

        return `
            <div class="report-summary">
                <div class="report-stat"><span>Sales value</span><strong>${money(total)}</strong></div>
                <div class="report-stat"><span>Invoices</span><strong>${rows.length}</strong></div>
                <div class="report-stat"><span>GST collected</span><strong>${money(gst)}</strong></div>
                <div class="report-stat"><span>Pending balance</span><strong>${money(pending)}</strong></div>
            </div>

            <div class="grid grid-2">
                <section class="card">
                    <div class="card-header"><div><h2>Daily sales</h2><p>${formatDate(fromDate)} to ${formatDate(toDate)}</p></div></div>
                    <div class="card-body card-body-tight">
                        ${daily.size === 0 ? emptyState("fa-chart-line", "No sales in this range", "Choose a different date range or create a bill.") : `
                            <div class="table-wrap">
                                <table>
                                    <thead><tr><th>Date</th><th>Invoices</th><th>Sales</th><th>GST</th></tr></thead>
                                    <tbody>
                                        ${[...daily.entries()].sort((a, b) => b[0].localeCompare(a[0])).map(([date, row]) => `
                                            <tr><td class="nowrap">${formatDate(date)}</td><td class="table-number">${row.count}</td><td class="table-total">${money(row.total)}</td><td class="table-number">${money(row.gst)}</td></tr>
                                        `).join("")}
                                    </tbody>
                                </table>
                            </div>
                        `}
                    </div>
                </section>

                <section class="card">
                    <div class="card-header"><div><h2>Product-wise sales</h2><p>Quantities include all invoice units</p></div></div>
                    <div class="card-body card-body-tight">
                        ${byProduct.size === 0 ? emptyState("fa-boxes-stacked", "No product sales", "Product-wise figures appear after invoices are saved.") : `
                            <div class="table-wrap">
                                <table>
                                    <thead><tr><th>Product</th><th>Quantity</th><th>Sales</th><th>GST</th></tr></thead>
                                    <tbody>
                                        ${[...byProduct.values()].sort((a, b) => b.total - a.total).map((row) => `
                                            <tr><td><strong>${escapeHtml(row.name)}</strong></td><td class="table-number">${escapeHtml(String(round2(row.quantity)))}</td><td class="table-total">${money(row.total)}</td><td class="table-number">${money(row.gst)}</td></tr>
                                        `).join("")}
                                    </tbody>
                                </table>
                            </div>
                        `}
                    </div>
                </section>
            </div>
        `;
    }

    function inventoryReport() {
        const active = products.filter((product) => product.active !== false);
        const cost = active.reduce((sum, product) => sum + Number(product.quantity) * Number(product.purchasePrice), 0);
        const retail = active.reduce((sum, product) => sum + Number(product.quantity) * Number(product.sellingPrice), 0);
        const categories = new Map();
        active.forEach((product) => {
            if (!categories.has(product.category)) categories.set(product.category, { count: 0, quantity: 0, cost: 0 });
            const row = categories.get(product.category);
            row.count += 1;
            row.quantity += Number(product.quantity) || 0;
            row.cost += (Number(product.quantity) || 0) * (Number(product.purchasePrice) || 0);
        });

        return `
            <div class="report-summary">
                <div class="report-stat"><span>Active products</span><strong>${active.length}</strong></div>
                <div class="report-stat"><span>Stock value at cost</span><strong>${money(cost)}</strong></div>
                <div class="report-stat"><span>Stock value at retail</span><strong>${money(retail)}</strong></div>
                <div class="report-stat"><span>Potential margin</span><strong>${money(retail - cost)}</strong></div>
            </div>
            <div class="grid grid-2">
                <section class="card">
                    <div class="card-header"><div><h2>By category</h2><p>Current stock position</p></div></div>
                    <div class="card-body card-body-tight">
                        ${categories.size === 0 ? emptyState("fa-boxes-stacked", "No products", "Add inventory to see this report.") : `
                            <div class="table-wrap"><table><thead><tr><th>Category</th><th>Products</th><th>Quantity</th><th>Cost value</th></tr></thead><tbody>
                                ${[...categories.entries()].map(([category, row]) => `<tr><td><strong>${escapeHtml(category)}</strong></td><td>${row.count}</td><td>${escapeHtml(String(round2(row.quantity)))}</td><td class="table-total">${money(row.cost)}</td></tr>`).join("")}
                            </tbody></table></div>
                        `}
                    </div>
                </section>
                <section class="card">
                    <div class="card-header"><div><h2>Product snapshot</h2><p>All active products</p></div></div>
                    <div class="card-body card-body-tight">
                        <div class="table-wrap"><table><thead><tr><th>Product</th><th>Stock</th><th>Cost</th><th>Retail</th></tr></thead><tbody>
                            ${active.length ? active.slice(0, 50).map((product) => `<tr><td>${escapeHtml(product.name)}</td><td class="table-number">${escapeHtml(String(product.quantity))}</td><td>${money(product.purchasePrice)}</td><td>${money(product.sellingPrice)}</td></tr>`).join("") : tableEmpty(4, "No products.")}
                        </tbody></table></div>
                    </div>
                </section>
            </div>
        `;
    }

    function lowStockReport() {
        const low = products.filter((product) => product.active !== false && Number(product.quantity) <= Number(product.minimumStock));
        return `
            <div class="report-summary">
                <div class="report-stat"><span>Low-stock products</span><strong class="${low.length ? "text-warning" : "text-success"}">${low.length}</strong></div>
                <div class="report-stat"><span>Out of stock</span><strong class="${low.filter((product) => Number(product.quantity) <= 0).length ? "text-danger" : "text-success"}">${low.filter((product) => Number(product.quantity) <= 0).length}</strong></div>
                <div class="report-stat"><span>Minimum stock units</span><strong>${escapeHtml(String(low.reduce((sum, product) => sum + Number(product.minimumStock || 0), 0)))}</strong></div>
                <div class="report-stat"><span>Reorder cost estimate</span><strong>${money(low.reduce((sum, product) => sum + Math.max(0, Number(product.minimumStock) - Number(product.quantity)) * Number(product.purchasePrice), 0))}</strong></div>
            </div>
            <section class="card">
                <div class="card-header"><div><h2>Reorder list</h2><p>Products at or below minimum stock</p></div></div>
                <div class="card-body card-body-tight">
                    ${low.length === 0 ? emptyState("fa-circle-check", "Stock levels look healthy", "No product is at or below its minimum stock level.") : `
                        <div class="table-wrap"><table><thead><tr><th>Product</th><th>Category</th><th>Available</th><th>Minimum</th><th>Shortfall</th><th>Status</th></tr></thead><tbody>
                            ${low.map((product) => `<tr><td><strong>${escapeHtml(product.name)}</strong></td><td>${escapeHtml(product.category)}</td><td class="table-number">${escapeHtml(String(product.quantity))} ${escapeHtml(product.unit || "")}</td><td class="table-number">${escapeHtml(String(product.minimumStock))}</td><td class="table-number">${escapeHtml(String(Math.max(0, Number(product.minimumStock) - Number(product.quantity))))}</td><td>${statusBadge(Number(product.quantity) <= 0 ? "Out of stock" : "Low stock")}</td></tr>`).join("")}
                        </tbody></table></div>
                    `}
                </div>
            </section>
        `;
    }

    function pendingReport() {
        const pending = rangeSales().filter((sale) => Number(sale.balanceDue) > 0);
        const total = pending.reduce((sum, sale) => sum + Number(sale.balanceDue), 0);
        return `
            <div class="report-summary">
                <div class="report-stat"><span>Pending invoices</span><strong>${pending.length}</strong></div>
                <div class="report-stat"><span>Total outstanding</span><strong>${money(total)}</strong></div>
                <div class="report-stat"><span>Largest balance</span><strong>${money(Math.max(0, ...pending.map((sale) => Number(sale.balanceDue) || 0)))}</strong></div>
                <div class="report-stat"><span>Date range</span><strong style="font-size:13px;">${formatDate(fromDate)} – ${formatDate(toDate)}</strong></div>
            </div>
            <section class="card">
                <div class="card-header"><div><h2>Payments to collect</h2><p>Completed sales with a balance due</p></div></div>
                <div class="card-body card-body-tight">
                    ${pending.length === 0 ? emptyState("fa-circle-check", "No pending payments", "Every invoice in this date range is fully paid.") : `
                        <div class="table-wrap"><table><thead><tr><th>Invoice</th><th>Customer</th><th>Date</th><th>Total</th><th>Received</th><th>Balance</th><th>Status</th></tr></thead><tbody>
                            ${pending.map((sale) => `<tr><td><a href="invoice.html?id=${encodeURIComponent(sale.id)}"><strong>${escapeHtml(sale.invoiceNumber)}</strong></a></td><td>${escapeHtml(sale.customer?.name || "—")}</td><td class="nowrap">${formatDate(sale.billDate)}</td><td>${money(sale.grandTotal)}</td><td>${money(sale.amountReceived)}</td><td class="table-total text-warning">${money(sale.balanceDue)}</td><td>${statusBadge(sale.paymentStatus)}</td></tr>`).join("")}
                        </tbody></table></div>
                    `}
                </div>
            </section>
        `;
    }

    function attendanceReport() {
        const records = rangeAttendance();
        const summary = new Map();
        records.forEach((record) => {
            if (!summary.has(record.workerId)) summary.set(record.workerId, { present: 0, absent: 0, halfDay: 0 });
            const row = summary.get(record.workerId);
            if (record.status === "Present") row.present += 1;
            if (record.status === "Absent") row.absent += 1;
            if (record.status === "Half-day") row.halfDay += 1;
        });
        const workersById = new Map(workers.map((worker) => [worker.id, worker]));
        const totalMarked = records.length;
        return `
            <div class="report-summary">
                <div class="report-stat"><span>Workers marked</span><strong>${summary.size}</strong></div>
                <div class="report-stat"><span>Present records</span><strong class="text-success">${records.filter((record) => record.status === "Present").length}</strong></div>
                <div class="report-stat"><span>Absent records</span><strong class="text-danger">${records.filter((record) => record.status === "Absent").length}</strong></div>
                <div class="report-stat"><span>Attendance records</span><strong>${totalMarked}</strong></div>
            </div>
            <div class="grid grid-2">
                <section class="card">
                    <div class="card-header"><div><h2>Worker summary</h2><p>${formatDate(fromDate)} to ${formatDate(toDate)}</p></div></div>
                    <div class="card-body card-body-tight">
                        ${summary.size === 0 ? emptyState("fa-user-check", "No attendance in this range", "Save attendance for a date in this range.") : `
                            <div class="table-wrap"><table><thead><tr><th>Worker</th><th>Present</th><th>Absent</th><th>Half-day</th></tr></thead><tbody>
                                ${[...summary.entries()].map(([workerId, row]) => `<tr><td><strong>${escapeHtml(workersById.get(workerId)?.name || "Unknown")}</strong></td><td class="text-success">${row.present}</td><td class="text-danger">${row.absent}</td><td class="text-warning">${row.halfDay}</td></tr>`).join("")}
                            </tbody></table></div>
                        `}
                    </div>
                </section>
                <section class="card">
                    <div class="card-header"><div><h2>Recent marks</h2><p>Latest records in this range</p></div></div>
                    <div class="card-body card-body-tight">
                        ${records.length === 0 ? emptyState("fa-clock", "No records", "No attendance records in this date range.") : `
                            <div class="table-wrap"><table><thead><tr><th>Date</th><th>Worker</th><th>Status</th></tr></thead><tbody>
                                ${records.slice(0, 40).map((record) => `<tr><td class="nowrap">${formatDate(record.date)}</td><td>${escapeHtml(workersById.get(record.workerId)?.name || "Unknown")}</td><td>${statusBadge(record.status)}</td></tr>`).join("")}
                            </tbody></table></div>
                        `}
                    </div>
                </section>
            </div>
        `;
    }

    function stockHistoryReport() {
        const records = rangeHistory();
        return `
            <div class="report-summary">
                <div class="report-stat"><span>Movements</span><strong>${records.length}</strong></div>
                <div class="report-stat"><span>Stock added</span><strong class="text-success">${escapeHtml(String(round2(records.filter((record) => Number(record.quantityChange) > 0).reduce((sum, record) => sum + Number(record.quantityChange), 0))))}</strong></div>
                <div class="report-stat"><span>Stock removed</span><strong class="text-danger">${escapeHtml(String(Math.abs(round2(records.filter((record) => Number(record.quantityChange) < 0).reduce((sum, record) => sum + Number(record.quantityChange), 0)))))}</strong></div>
                <div class="report-stat"><span>Date range</span><strong style="font-size:13px;">${formatDate(fromDate)} – ${formatDate(toDate)}</strong></div>
            </div>
            <section class="card">
                <div class="card-header"><div><h2>Stock movement register</h2><p>Sales, cancellations, opening stock and adjustments</p></div></div>
                <div class="card-body card-body-tight">
                    ${records.length === 0 ? emptyState("fa-clock-rotate-left", "No stock movements", "No movements were recorded in this date range.") : `
                        <div class="table-wrap"><table><thead><tr><th>Date</th><th>Product</th><th>Type</th><th>Change</th><th>Stock after</th><th>Reason</th></tr></thead><tbody>
                            ${records.slice(0, 100).map((record) => `<tr><td class="nowrap">${formatDate(record.createdAt)}</td><td><strong>${escapeHtml(record.productName)}</strong></td><td>${escapeHtml(record.type || "—")}</td><td class="table-number ${Number(record.quantityChange) < 0 ? "text-danger" : "text-success"}">${Number(record.quantityChange) > 0 ? "+" : ""}${escapeHtml(String(record.quantityChange))}</td><td>${escapeHtml(String(record.newQuantity ?? "—"))}</td><td>${escapeHtml(record.reason || "—")}</td></tr>`).join("")}
                        </tbody></table></div>
                    `}
                </div>
            </section>
        `;
    }

    function exportReport() {
        if (tab === "sales") {
            const daily = new Map();
            rangeSales().forEach((sale) => {
                const key = dateKey(sale.billDate);
                if (!daily.has(key)) daily.set(key, { count: 0, total: 0, gst: 0 });
                const row = daily.get(key);
                row.count += 1;
                row.total += Number(sale.grandTotal || 0);
                row.gst += Number(sale.gstTotal || 0);
            });
            csvDownload("sales-report.csv", [
                ["Date", "Invoices", "Sales", "GST"],
                ...[...daily.entries()].map(([date, row]) => [date, row.count, row.total.toFixed(2), row.gst.toFixed(2)])
            ]);
            return;
        }
        if (tab === "inventory" || tab === "low-stock") {
            const rows = products.filter((product) => product.active !== false && (tab === "inventory" || Number(product.quantity) <= Number(product.minimumStock)));
            csvDownload(`${tab}-report.csv`, [
                ["Product", "Category", "Unit", "Quantity", "Minimum", "Purchase price", "Selling price", "Cost value"],
                ...rows.map((product) => [product.name, product.category, product.unit, product.quantity, product.minimumStock, product.purchasePrice, product.sellingPrice, (Number(product.quantity) * Number(product.purchasePrice)).toFixed(2)])
            ]);
            return;
        }
        if (tab === "pending") {
            const rows = rangeSales().filter((sale) => Number(sale.balanceDue) > 0);
            csvDownload("pending-payments.csv", [
                ["Invoice", "Customer", "Date", "Total", "Received", "Balance"],
                ...rows.map((sale) => [sale.invoiceNumber, sale.customer?.name || "", dateKey(sale.billDate), Number(sale.grandTotal).toFixed(2), Number(sale.amountReceived).toFixed(2), Number(sale.balanceDue).toFixed(2)])
            ]);
            return;
        }
        if (tab === "attendance") {
            csvDownload("attendance-report.csv", [
                ["Date", "Worker ID", "Worker", "Status", "Note"],
                ...rangeAttendance().map((record) => [record.date, record.workerId, workers.find((worker) => worker.id === record.workerId)?.name || "", record.status, record.note || ""])
            ]);
            return;
        }
        csvDownload("stock-movements.csv", [
            ["Date", "Product", "Type", "Change", "Stock after", "Reason"],
            ...rangeHistory().map((record) => [dateKey(record.createdAt), record.productName, record.type, record.quantityChange, record.newQuantity, record.reason || ""])
        ]);
    }

    function dateKey(value) {
        const date = parseDateValue(value);
        if (!date) return "";
        const offset = date.getTimezoneOffset() * 60000;
        return new Date(date.getTime() - offset).toISOString().slice(0, 10);
    }

    function timeOf(value) {
        const date = parseDateValue(value);
        return date ? date.getTime() : 0;
    }
}
