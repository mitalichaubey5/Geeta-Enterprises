// ============================================================
// Quotations
// ============================================================

import { requireOwner } from "./auth.js";
import { renderShell, pageHeader } from "./layout.js";
import {
    listProducts,
    listQuotations,
    getSettings,
    saveQuotation,
    cancelQuotation,
    firestoreErrorMessage
} from "./data.js";
import {
    escapeHtml,
    money,
    round2,
    formatDate,
    statusBadge,
    openModal,
    toast,
    loadingState,
    emptyState,
    tableEmpty,
    formatDateTime
} from "./ui.js";
import { printInvoice, whatsappQuotationLink } from "./invoice-print.js";

const session = await requireOwner();
if (session) {
    const content = renderShell({
        active: "quotations",
        title: "Quotations",
        subtitle: "Prepare estimates, follow up and convert accepted quotes into invoices.",
        actions: `<button class="btn btn-primary" id="new-quotation"><i class="fa-solid fa-plus"></i> New quotation</button>`
    });

    let products = [];
    let quotations = [];
    let settings = null;
    let search = "";
    let statusFilter = "all";

    content.innerHTML = loadingState("Loading quotations…");
    initialise();

    async function initialise() {
        try {
            [products, quotations, settings] = await Promise.all([
                listProducts({ includeInactive: false, max: 500 }),
                listQuotations(400),
                getSettings()
            ]);
            renderPage();
        } catch (error) {
            console.error(error);
            content.innerHTML = `
                <div class="alert alert-error">
                    <i class="fa-solid fa-circle-exclamation"></i>
                    <div><strong>Quotations could not load.</strong><br>${escapeHtml(firestoreErrorMessage(error))}</div>
                </div>
            `;
        }
    }

    function renderPage() {
        const total = quotations.length;
        const pending = quotations.filter((quote) => ["draft", "sent", "accepted"].includes(quote.status)).length;
        const converted = quotations.filter((quote) => quote.status === "converted").length;
        const value = quotations.filter((quote) => quote.status !== "cancelled").reduce((sum, quote) => sum + Number(quote.grandTotal || 0), 0);

        content.innerHTML = `
            ${pageHeader({
                eyebrow: "Estimates",
                title: "Quotations",
                description: "Share an estimate without touching stock. Convert only when the customer accepts.",
                actions: `<button class="btn btn-primary" id="new-quotation-top"><i class="fa-solid fa-plus"></i> New quotation</button>`
            })}

            <section class="kpi-grid">
                ${kpi("Total quotations", String(total), "fa-file-signature", "teal", "All estimates")}
                ${kpi("Open quotations", String(pending), "fa-clock", "amber", "Draft, sent or accepted")}
                ${kpi("Converted", String(converted), "fa-arrow-right-arrow-left", "blue", "Turned into invoices")}
                ${kpi("Quoted value", money(value), "fa-indian-rupee-sign", "green", "Excluding cancelled")}
            </section>

            <section class="card">
                <div class="card-header">
                    <div><h2>Quotation history</h2><p id="quote-result-count">—</p></div>
                    <button class="btn btn-sm btn-primary" id="new-quotation-list"><i class="fa-solid fa-plus"></i> New</button>
                </div>
                <div class="card-body">
                    <div class="toolbar">
                        <div class="search-box">
                            <i class="fa-solid fa-magnifying-glass"></i>
                            <input type="search" id="quote-search" placeholder="Quotation number or customer" value="${escapeHtml(search)}">
                        </div>
                        <div class="toolbar-group">
                            <select id="quote-status" aria-label="Filter quotation status">
                                <option value="all" ${statusFilter === "all" ? "selected" : ""}>All statuses</option>
                                <option value="draft" ${statusFilter === "draft" ? "selected" : ""}>Draft</option>
                                <option value="sent" ${statusFilter === "sent" ? "selected" : ""}>Sent</option>
                                <option value="accepted" ${statusFilter === "accepted" ? "selected" : ""}>Accepted</option>
                                <option value="converted" ${statusFilter === "converted" ? "selected" : ""}>Converted</option>
                                <option value="cancelled" ${statusFilter === "cancelled" ? "selected" : ""}>Cancelled</option>
                                <option value="rejected" ${statusFilter === "rejected" ? "selected" : ""}>Rejected</option>
                            </select>
                        </div>
                    </div>
                    <div id="quotation-table"></div>
                </div>
            </section>
        `;

        document.getElementById("new-quotation")?.addEventListener("click", () => openQuotationForm());
        document.getElementById("new-quotation-top")?.addEventListener("click", () => openQuotationForm());
        document.getElementById("new-quotation-list")?.addEventListener("click", () => openQuotationForm());
        document.getElementById("quote-search")?.addEventListener("input", (event) => {
            search = event.target.value.trim();
            renderTable();
        });
        document.getElementById("quote-status")?.addEventListener("change", (event) => {
            statusFilter = event.target.value;
            renderTable();
        });

        renderTable();
    }

    function filteredQuotations() {
        return quotations.filter((quote) => {
            if (statusFilter !== "all" && quote.status !== statusFilter) return false;
            if (!search) return true;
            const haystack = `${quote.quotationNumber || ""} ${quote.customer?.name || ""} ${quote.customer?.phone || ""}`.toLowerCase();
            return haystack.includes(search.toLowerCase());
        });
    }

    function renderTable() {
        const filtered = filteredQuotations();
        const count = document.getElementById("quote-result-count");
        if (count) count.textContent = `${filtered.length} quotation${filtered.length === 1 ? "" : "s"} found`;
        const container = document.getElementById("quotation-table");
        if (!container) return;

        if (filtered.length === 0) {
            container.innerHTML = emptyState("fa-file-signature", "No quotations found", "Create a quotation or adjust the search and status filter.");
            return;
        }

        container.innerHTML = `
            <div class="table-wrap">
                <table>
                    <thead>
                        <tr><th>Quotation</th><th>Customer</th><th>Date</th><th>Valid until</th><th>Total</th><th>Status</th><th>Actions</th></tr>
                    </thead>
                    <tbody>
                        ${filtered.map((quote) => `
                            <tr>
                                <td><strong>${escapeHtml(quote.quotationNumber || "—")}</strong></td>
                                <td><div class="table-stack"><strong>${escapeHtml(quote.customer?.name || "—")}</strong><span>${escapeHtml(quote.customer?.phone || "")}</span></div></td>
                                <td class="nowrap">${formatDate(quote.createdAt)}</td>
                                <td class="nowrap">${quote.validUntil ? formatDate(quote.validUntil) : "—"}</td>
                                <td class="table-total">${money(quote.grandTotal)}</td>
                                <td>${statusBadge(quote.status || "draft")}</td>
                                <td>
                                    <div class="table-actions">
                                        <button class="btn btn-sm btn-secondary" data-view="${escapeHtml(quote.id)}" title="View quotation"><i class="fa-solid fa-eye"></i></button>
                                        <button class="btn btn-sm btn-secondary" data-print="${escapeHtml(quote.id)}" title="Print quotation"><i class="fa-solid fa-print"></i></button>
                                        <button class="btn btn-sm btn-secondary" data-whatsapp-quote="${escapeHtml(quote.id)}" title="Share quotation on WhatsApp"><i class="fa-brands fa-whatsapp"></i></button>
                                        ${!["converted", "cancelled", "rejected"].includes(quote.status) ? `
                                            <button class="btn btn-sm btn-secondary" data-edit="${escapeHtml(quote.id)}" title="Edit quotation"><i class="fa-solid fa-pen"></i></button>
                                            <a class="btn btn-sm btn-primary" href="billing.html?quote=${encodeURIComponent(quote.id)}" title="Convert to invoice"><i class="fa-solid fa-arrow-right"></i></a>
                                        ` : ""}
                                        ${!["converted", "cancelled"].includes(quote.status) ? `<button class="btn btn-sm btn-secondary" data-cancel="${escapeHtml(quote.id)}" title="Cancel quotation"><i class="fa-solid fa-ban"></i></button>` : ""}
                                    </div>
                                </td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>
        `;

        document.querySelectorAll("[data-view]").forEach((button) => {
            button.addEventListener("click", () => {
                const quote = quotations.find((item) => item.id === button.dataset.view);
                if (quote) showQuotation(quote);
            });
        });
        document.querySelectorAll("[data-print]").forEach((button) => {
            button.addEventListener("click", () => {
                const quote = quotations.find((item) => item.id === button.dataset.print);
                if (quote) printQuotation(quote);
            });
        });
        document.querySelectorAll("[data-whatsapp-quote]").forEach((button) => {
            button.addEventListener("click", () => {
                const quote = quotations.find((item) => item.id === button.dataset.whatsappQuote);
                if (quote) window.open(whatsappQuotationLink(quote, settings), "_blank", "noopener");
            });
        });
        document.querySelectorAll("[data-edit]").forEach((button) => {
            button.addEventListener("click", () => {
                const quote = quotations.find((item) => item.id === button.dataset.edit);
                if (quote) openQuotationForm(quote);
            });
        });
        document.querySelectorAll("[data-cancel]").forEach((button) => {
            button.addEventListener("click", () => {
                const quote = quotations.find((item) => item.id === button.dataset.cancel);
                if (quote) openCancelDialog(quote);
            });
        });
    }

    function openQuotationForm(quote = null) {
        const editing = Boolean(quote);
        let quoteItems = (quote?.items || []).map((item) => {
            const product = products.find((entry) => entry.id === item.productId);
            return {
                productId: item.productId,
                productName: item.productName,
                unit: item.unit || product?.unit || "Piece",
                stock: Number(product?.quantity ?? 0),
                quantity: Number(item.quantity) || 1,
                rate: Number(item.rate) || 0,
                discount: Number(item.discount) || 0,
                gstRate: Number(item.gstRate) || 0
            };
        });

        const body = document.createElement("div");
        body.innerHTML = `
            <div class="form-grid">
                <div class="form-group">
                    <label for="q-name">Customer name *</label>
                    <input id="q-name" value="${escapeHtml(quote?.customer?.name || "")}" placeholder="Customer or company" required>
                </div>
                <div class="form-group">
                    <label for="q-phone">Mobile number</label>
                    <input id="q-phone" value="${escapeHtml(quote?.customer?.phone || "")}" placeholder="Phone number">
                </div>
                <div class="form-group">
                    <label for="q-gstin">GSTIN</label>
                    <input id="q-gstin" value="${escapeHtml(quote?.customer?.gstin || "")}" placeholder="Optional">
                </div>
                <div class="form-group">
                    <label for="q-valid">Valid until</label>
                    <input id="q-valid" type="date" value="${escapeHtml(quote?.validUntil || "")}">
                </div>
                <div class="form-group">
                    <label for="q-status">Status</label>
                    <select id="q-status">
                        ${["draft", "sent", "accepted"].map((status) => `<option value="${status}" ${quote?.status === status ? "selected" : ""}>${status.charAt(0).toUpperCase() + status.slice(1)}</option>`).join("")}
                    </select>
                </div>
                <div class="form-group">
                    <label for="q-address">Address</label>
                    <input id="q-address" value="${escapeHtml(quote?.customer?.address || "")}" placeholder="Customer address">
                </div>
                <div class="form-group span-2">
                    <label for="q-notes">Notes</label>
                    <textarea id="q-notes" placeholder="Terms, delivery expectation or note">${escapeHtml(quote?.notes || "")}</textarea>
                </div>
            </div>

            <div class="divider"></div>
            <div class="product-picker">
                <div class="form-group">
                    <label for="q-search">Search product</label>
                    <div class="search-box"><i class="fa-solid fa-magnifying-glass"></i><input id="q-search" type="search" placeholder="Name or category"></div>
                </div>
                <div class="form-group">
                    <label for="q-product">Product</label>
                    <select id="q-product">
                        <option value="">Choose a product</option>
                        ${products.map((product) => `<option value="${escapeHtml(product.id)}">${escapeHtml(product.name)} — ${escapeHtml(String(product.quantity))} ${escapeHtml(product.unit || "")}</option>`).join("")}
                    </select>
                </div>
                <button type="button" class="btn btn-secondary" id="q-add" style="margin-bottom:1px;"><i class="fa-solid fa-plus"></i> Add</button>
            </div>
            <div id="q-items" class="mt-16"></div>

            <div class="grid grid-2 mt-16">
                <div></div>
                <div class="summary-list" id="q-summary"></div>
            </div>
        `;

        const footer = `
            <button type="button" class="btn btn-secondary" data-close>Cancel</button>
            <button type="button" class="btn btn-primary" data-save>${editing ? "Save quotation" : "Create quotation"}</button>
        `;
        const modal = openModal({
            title: editing ? "Edit quotation" : "New quotation",
            body,
            footer,
            size: "xl"
        });

        const itemsContainer = modal.element.querySelector("#q-items");
        const summaryContainer = modal.element.querySelector("#q-summary");

        function renderItems() {
            if (quoteItems.length === 0) {
                itemsContainer.innerHTML = `<div class="empty-state" style="padding:26px;"><div class="empty-icon"><i class="fa-solid fa-cart-plus"></i></div><h3>No items yet</h3><p>Add products to build this quotation.</p></div>`;
            } else {
                itemsContainer.innerHTML = `
                    <div class="table-wrap">
                        <table>
                            <thead><tr><th>Product</th><th>Qty</th><th>Rate</th><th>Discount</th><th>GST %</th><th>Total</th><th></th></tr></thead>
                            <tbody>
                                ${quoteItems.map((item, index) => `
                                    <tr>
                                        <td><div class="table-stack"><strong>${escapeHtml(item.productName)}</strong><span>${escapeHtml(item.unit)}</span></div></td>
                                        <td><input class="line-item-input" type="number" min="0.01" step="0.01" value="${escapeHtml(String(item.quantity))}" data-q-field="quantity" data-index="${index}"></td>
                                        <td><input class="line-item-input" type="number" min="0" step="0.01" value="${escapeHtml(String(item.rate))}" data-q-field="rate" data-index="${index}"></td>
                                        <td><input class="line-item-input" type="number" min="0" step="0.01" value="${escapeHtml(String(item.discount))}" data-q-field="discount" data-index="${index}"></td>
                                        <td><input class="line-item-input" type="number" min="0" max="50" step="0.01" value="${escapeHtml(String(item.gstRate))}" data-q-field="gstRate" data-index="${index}"></td>
                                        <td class="table-total">${money(lineTotal(item))}</td>
                                        <td><button type="button" class="btn btn-sm btn-secondary btn-icon" data-q-remove="${index}"><i class="fa-solid fa-xmark"></i></button></td>
                                    </tr>
                                `).join("")}
                            </tbody>
                        </table>
                    </div>
                `;
                itemsContainer.querySelectorAll("[data-q-field]").forEach((input) => {
                    input.addEventListener("change", () => {
                        const index = Number(input.dataset.index);
                        const field = input.dataset.qField;
                        let value = Number(input.value);
                        if (!Number.isFinite(value) || value < 0) value = 0;
                        if (field === "quantity" && value <= 0) value = 0.01;
                        if (field === "gstRate") value = Math.min(50, value);
                        if (field === "discount") value = Math.min(value, round2(quoteItems[index].quantity * quoteItems[index].rate));
                        quoteItems[index][field] = value;
                        renderItems();
                    });
                });
                itemsContainer.querySelectorAll("[data-q-remove]").forEach((button) => {
                    button.addEventListener("click", () => {
                        quoteItems.splice(Number(button.dataset.qRemove), 1);
                        renderItems();
                    });
                });
            }
            updateSummary();
        }

        function updateSummary() {
            const totals = calculateTotals(quoteItems);
            summaryContainer.innerHTML = `
                <div class="summary-row"><span>Subtotal</span><strong>${money(totals.subtotal)}</strong></div>
                <div class="summary-row"><span>Discount</span><strong>${money(totals.discountTotal)}</strong></div>
                <div class="summary-row"><span>Taxable amount</span><strong>${money(totals.taxableAmount)}</strong></div>
                <div class="summary-row"><span>GST</span><strong>${money(totals.gstTotal)}</strong></div>
                <div class="summary-row total"><span>Grand total</span><strong>${money(totals.grandTotal)}</strong></div>
            `;
        }

        modal.element.querySelector("#q-search").addEventListener("input", (event) => {
            const term = event.target.value.toLowerCase().trim();
            const select = modal.element.querySelector("#q-product");
            Array.from(select.options).forEach((option, index) => {
                if (index === 0) return;
                option.hidden = term && !option.text.toLowerCase().includes(term);
            });
        });

        modal.element.querySelector("#q-add").addEventListener("click", () => {
            const select = modal.element.querySelector("#q-product");
            const product = products.find((entry) => entry.id === select.value);
            if (!product) {
                toast("Choose a product first.", "warning");
                return;
            }
            if (quoteItems.some((item) => item.productId === product.id)) {
                toast("This product is already in the quotation.", "warning");
                return;
            }
            quoteItems.push({
                productId: product.id,
                productName: product.name,
                unit: product.unit || "Piece",
                stock: Number(product.quantity),
                quantity: 1,
                rate: Number(product.sellingPrice),
                discount: 0,
                gstRate: Number(product.gstRate ?? settings.defaultGstRate ?? 18)
            });
            select.value = "";
            renderItems();
        });

        modal.element.querySelector("[data-close]").addEventListener("click", modal.close);
        const saveButton = modal.element.querySelector("[data-save]");
        saveButton.addEventListener("click", async () => {
            const name = modal.element.querySelector("#q-name").value.trim();
            if (!name) {
                toast("Enter the customer name.", "warning");
                return;
            }
            if (quoteItems.length === 0) {
                toast("Add at least one product.", "warning");
                return;
            }

            const payload = {
                quotationId: quote?.id || null,
                customer: {
                    name,
                    phone: modal.element.querySelector("#q-phone").value.trim(),
                    gstin: modal.element.querySelector("#q-gstin").value.trim(),
                    address: modal.element.querySelector("#q-address").value.trim()
                },
                items: quoteItems.map((item) => ({
                    productId: item.productId,
                    quantity: item.quantity,
                    rate: item.rate,
                    discount: item.discount,
                    gstRate: item.gstRate
                })),
                notes: modal.element.querySelector("#q-notes").value,
                validUntil: modal.element.querySelector("#q-valid").value,
                status: modal.element.querySelector("#q-status").value
            };

            saveButton.disabled = true;
            try {
                await saveQuotation(payload);
                modal.close();
                toast(editing ? "Quotation updated." : "Quotation created.");
                quotations = await listQuotations(400);
                renderPage();
            } catch (error) {
                console.error(error);
                toast(firestoreErrorMessage(error), "error");
                saveButton.disabled = false;
            }
        });

        renderItems();
    }

    function showQuotation(quote) {
        const modal = openModal({
            title: `Quotation ${quote.quotationNumber || ""}`,
            size: "lg",
            body: `
                <div class="flex-between mb-16">
                    <div><span class="text-muted" style="font-size:10px;">Customer</span><strong style="display:block;">${escapeHtml(quote.customer?.name || "—")}</strong></div>
                    <div>${statusBadge(quote.status)}</div>
                </div>
                <div class="table-wrap">
                    <table>
                        <thead><tr><th>Item</th><th>Qty</th><th>Rate</th><th>GST</th><th>Total</th></tr></thead>
                        <tbody>
                            ${(quote.items || []).length ? quote.items.map((item) => `
                                <tr><td>${escapeHtml(item.productName)}</td><td>${escapeHtml(String(item.quantity))}</td><td>${money(item.rate)}</td><td>${escapeHtml(String(item.gstRate))}%</td><td class="table-total">${money(item.total)}</td></tr>
                            `).join("") : tableEmpty(5, "No items")}
                        </tbody>
                    </table>
                </div>
                <div class="summary-list mt-16">
                    <div class="summary-row"><span>Subtotal</span><strong>${money(quote.subtotal)}</strong></div>
                    <div class="summary-row"><span>Discount</span><strong>${money(quote.discountTotal)}</strong></div>
                    <div class="summary-row"><span>GST</span><strong>${money(quote.gstTotal)}</strong></div>
                    <div class="summary-row total"><span>Grand total</span><strong>${money(quote.grandTotal)}</strong></div>
                </div>
                ${quote.notes ? `<div class="alert alert-info mt-16"><i class="fa-solid fa-note-sticky"></i><div>${escapeHtml(quote.notes)}</div></div>` : ""}
                ${renderStatusHistory(quote)}
            `,
            footer: `
                <button type="button" class="btn btn-secondary" data-close>Close</button>
                <button type="button" class="btn btn-secondary" data-whatsapp><i class="fa-brands fa-whatsapp"></i> WhatsApp</button>
                <button type="button" class="btn btn-secondary" data-print><i class="fa-solid fa-print"></i> Print / Save PDF</button>
                ${!["converted", "cancelled", "rejected"].includes(quote.status) ? `<a class="btn btn-primary" href="billing.html?quote=${encodeURIComponent(quote.id)}"><i class="fa-solid fa-arrow-right"></i> Convert to invoice</a>` : ""}
            `
        });
        modal.element.querySelector("[data-close]").addEventListener("click", modal.close);
        modal.element.querySelector("[data-print]").addEventListener("click", () => printQuotation(quote));
        modal.element.querySelector("[data-whatsapp]").addEventListener("click", () => {
            window.open(whatsappQuotationLink(quote, settings), "_blank", "noopener");
        });
    }

    function renderStatusHistory(quote) {
        const history = Array.isArray(quote.statusHistory) ? [...quote.statusHistory] : [];
        if (history.length === 0) return "";
        return `
            <div class="divider"></div>
            <h3 style="font-size:12px;margin-bottom:8px;">Status history</h3>
            <div class="summary-list">
                ${history.map((entry) => `
                    <div class="summary-row">
                        <span>${escapeHtml(entry.status || "—")}${entry.reason ? ` — ${escapeHtml(entry.reason)}` : ""}${entry.saleNumber ? ` — ${escapeHtml(entry.saleNumber)}` : ""}</span>
                        <strong>${formatDateTime(entry.at)}</strong>
                    </div>
                `).join("")}
            </div>
        `;
    }

    function printQuotation(quote) {
        try {
            printInvoice(quote, settings, "Quotation", "quotation");
        } catch (error) {
            toast(error.message, "error");
        }
    }

    function openCancelDialog(quote) {
        const body = document.createElement("form");
        body.id = "cancel-quote-form";
        body.innerHTML = `
            <div class="alert alert-warning mb-16"><i class="fa-solid fa-triangle-exclamation"></i><div>Cancel quotation <strong>${escapeHtml(quote.quotationNumber)}</strong>? It will remain in history.</div></div>
            <div class="form-group">
                <label for="quote-cancel-reason">Reason</label>
                <textarea id="quote-cancel-reason" required placeholder="Reason for cancelling this quotation"></textarea>
            </div>
        `;
        const modal = openModal({
            title: "Cancel quotation",
            body,
            footer: `<button type="button" class="btn btn-secondary" data-close>Keep quotation</button><button type="button" class="btn btn-danger" data-confirm>Cancel quotation</button>`,
            size: "sm"
        });
        modal.element.querySelector("[data-close]").addEventListener("click", modal.close);
        const confirmButton = modal.element.querySelector("[data-confirm]");
        confirmButton.addEventListener("click", async () => {
            const form = modal.element.querySelector("#cancel-quote-form");
            if (!form.reportValidity()) return;
            confirmButton.disabled = true;
            try {
                await cancelQuotation(quote.id, modal.element.querySelector("#quote-cancel-reason").value);
                modal.close();
                toast("Quotation cancelled.");
                quotations = await listQuotations(400);
                renderPage();
            } catch (error) {
                toast(firestoreErrorMessage(error), "error");
                confirmButton.disabled = false;
            }
        });
    }

    function calculateTotals(lines) {
        let subtotal = 0;
        let discountTotal = 0;
        let taxableAmount = 0;
        let gstTotal = 0;
        lines.forEach((item) => {
            const gross = round2(Number(item.quantity) * Number(item.rate));
            const discount = Math.min(gross, Math.max(0, Number(item.discount) || 0));
            const taxable = round2(gross - discount);
            const gst = round2(taxable * Number(item.gstRate) / 100);
            subtotal += gross;
            discountTotal += discount;
            taxableAmount += taxable;
            gstTotal += gst;
        });
        return {
            subtotal: round2(subtotal),
            discountTotal: round2(discountTotal),
            taxableAmount: round2(taxableAmount),
            gstTotal: round2(gstTotal),
            grandTotal: round2(taxableAmount + gstTotal)
        };
    }

    function lineTotal(item) {
        const gross = round2(Number(item.quantity) * Number(item.rate));
        const discount = Math.min(gross, Math.max(0, Number(item.discount) || 0));
        const taxable = round2(gross - discount);
        return round2(taxable + (taxable * Number(item.gstRate) / 100));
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
