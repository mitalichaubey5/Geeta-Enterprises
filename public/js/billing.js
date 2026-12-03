// ============================================================
// Billing and sales
// ============================================================

import { requireOwner } from "./auth.js";
import { renderShell, pageHeader } from "./layout.js";
import {
    listProducts,
    getSettings,
    createSale,
    listSales,
    getQuotation,
    firestoreErrorMessage
} from "./data.js";
import {
    escapeHtml,
    money,
    round2,
    todayISO,
    formatDate,
    statusBadge,
    openModal,
    confirmDialog,
    toast,
    setBusy,
    loadingState,
    pageParam
} from "./ui.js";
import { printInvoice, whatsappInvoiceLink } from "./invoice-print.js";
import { calculateInvoice, normaliseTaxType } from "./billing-calc.js";

const session = await requireOwner();
if (session) {
    const content = renderShell({
        active: "billing",
        title: "Billing",
        subtitle: "Create a GST invoice and update stock in one atomic transaction.",
        actions: `<a class="btn btn-secondary" href="invoice.html"><i class="fa-solid fa-file-lines"></i> Invoices</a>`
    });

    let products = [];
    let settings = null;
    let items = [];
    let quotationId = null;
    let saleId = newId();
    let saving = false;

    content.innerHTML = loadingState("Preparing billing…");
    initialise();

    async function initialise() {
        try {
            [products, settings] = await Promise.all([
                listProducts({ includeInactive: false, max: 500 }),
                getSettings()
            ]);

            renderPage();
            await loadQuoteFromUrl();
            await loadRecentInvoices();
        } catch (error) {
            console.error(error);
            content.innerHTML = `
                <div class="alert alert-error">
                    <i class="fa-solid fa-circle-exclamation"></i>
                    <div><strong>Billing could not load.</strong><br>${escapeHtml(firestoreErrorMessage(error))}</div>
                </div>
            `;
        }
    }

    function renderPage() {
        content.innerHTML = `
            ${pageHeader({
                eyebrow: "Sales desk",
                title: "Create invoice",
                description: "Choose products, confirm quantities and collect payment.",
                actions: `<button class="btn btn-secondary" id="clear-bill"><i class="fa-solid fa-eraser"></i> Clear bill</button>`
            })}

            <div id="quote-banner"></div>

            <div class="billing-layout">
                <div class="grid">
                    <section class="card">
                        <div class="card-header">
                            <div><h2>Customer details</h2><p>Required for the invoice and customer history</p></div>
                        </div>
                        <div class="card-body">
                            <div class="form-grid">
                                <div class="form-group">
                                    <label for="customer-name">Customer name *</label>
                                    <input id="customer-name" placeholder="Walk-in customer name" autocomplete="off" required>
                                </div>
                                <div class="form-group">
                                    <label for="customer-phone">Mobile number</label>
                                    <input id="customer-phone" type="tel" placeholder="10 digit mobile number" autocomplete="off">
                                </div>
                                <div class="form-group">
                                    <label for="customer-gstin">GSTIN</label>
                                    <input id="customer-gstin" placeholder="Customer GSTIN (optional)" autocomplete="off">
                                </div>
                                <div class="form-group">
                                    <label for="customer-address">Address</label>
                                    <input id="customer-address" placeholder="Billing address (optional)" autocomplete="off">
                                </div>
                            </div>
                        </div>
                    </section>

                    <section class="card">
                        <div class="card-header">
                            <div><h2>Invoice details</h2><p>The invoice number is assigned securely when you save</p></div>
                        </div>
                        <div class="card-body">
                            <div class="form-grid form-grid-3">
                                <div class="form-group">
                                    <label for="bill-date">Invoice date</label>
                                    <input id="bill-date" type="date" value="${todayISO()}">
                                </div>
                                <div class="form-group">
                                    <label for="payment-method">Payment method</label>
                                    <select id="payment-method">
                                        <option>Cash</option>
                                        <option>UPI</option>
                                        <option>Card</option>
                                        <option>Bank Transfer</option>
                                        <option>Other</option>
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label for="tax-type">GST treatment</label>
                                    <select id="tax-type">
                                        <option value="intra" ${normaliseTaxType(settings.defaultTaxType) === "intra" ? "selected" : ""}>Intra-state (CGST + SGST)</option>
                                        <option value="inter" ${normaliseTaxType(settings.defaultTaxType) === "inter" ? "selected" : ""}>Inter-state (IGST)</option>
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label for="invoice-number">Invoice number</label>
                                    <input id="invoice-number" value="Assigned on save" readonly>
                                </div>
                                <div class="form-group span-2">
                                    <label for="bill-notes">Notes</label>
                                    <input id="bill-notes" placeholder="Optional note printed on the invoice">
                                </div>
                            </div>
                        </div>
                    </section>

                    <section class="card">
                        <div class="card-header">
                            <div><h2>Add products</h2><p>Stock availability is checked again when the sale is saved</p></div>
                        </div>
                        <div class="card-body">
                            <div class="product-picker">
                                <div class="form-group">
                                    <label for="product-search">Search product</label>
                                    <div class="search-box">
                                        <i class="fa-solid fa-magnifying-glass"></i>
                                        <input id="product-search" type="search" placeholder="Name or category">
                                    </div>
                                </div>
                                <div class="form-group">
                                    <label for="product-select">Select product</label>
                                    <select id="product-select">
                                        <option value="">Choose a product</option>
                                        ${products.map((product) => `
                                            <option value="${escapeHtml(product.id)}">${escapeHtml(product.name)} — ${escapeHtml(String(product.quantity))} ${escapeHtml(product.unit || "")} available</option>
                                        `).join("")}
                                    </select>
                                </div>
                                <button type="button" class="btn btn-primary" id="add-product" style="margin-bottom:1px;">
                                    <i class="fa-solid fa-plus"></i> Add
                                </button>
                            </div>
                            <div class="mini-stat mt-16">
                                <div><span>Available stock</span><strong id="available-stock">—</strong></div>
                                <div><span>GST rate</span><strong id="product-gst">—</strong></div>
                            </div>
                        </div>
                    </section>

                    <section class="card">
                        <div class="card-header">
                            <div><h2>Bill items</h2><p id="item-count">No items added</p></div>
                        </div>
                        <div class="card-body card-body-tight">
                            <div id="bill-items"></div>
                        </div>
                    </section>

                    <section class="card">
                        <div class="card-header">
                            <div><h2>Recent invoices</h2><p>Latest saved sales</p></div>
                            <a class="btn btn-sm btn-secondary" href="invoice.html">View all</a>
                        </div>
                        <div class="card-body card-body-tight" id="recent-invoices">
                            ${loadingState("Loading recent invoices…")}
                        </div>
                    </section>
                </div>

                <aside class="billing-sidebar">
                    <section class="card">
                        <div class="card-header">
                            <div><h2>Invoice summary</h2><p>GST and payment calculation</p></div>
                            <span id="payment-status-badge">${statusBadge("pending")}</span>
                        </div>
                        <div class="card-body">
                            <div class="summary-list">
                                <div class="summary-row"><span>Subtotal</span><strong id="subtotal">${money(0)}</strong></div>
                                <div class="summary-row"><span>Item discount</span><strong id="discount-total">${money(0)}</strong></div>
                                <div class="summary-row"><span>Invoice discount</span><strong id="invoice-discount-total">${money(0)}</strong></div>
                                <div class="summary-row"><span>Taxable amount</span><strong id="taxable-total">${money(0)}</strong></div>
                                <div class="summary-row" id="cgst-row"><span>CGST</span><strong id="cgst-total">${money(0)}</strong></div>
                                <div class="summary-row" id="sgst-row"><span>SGST</span><strong id="sgst-total">${money(0)}</strong></div>
                                <div class="summary-row" id="igst-row" style="display:none;"><span>IGST</span><strong id="igst-total">${money(0)}</strong></div>
                                <div class="summary-row total"><span>Grand total</span><strong id="grand-total">${money(0)}</strong></div>
                            </div>

                            <div class="divider"></div>

                            <div class="form-group">
                                <label for="invoice-discount">Invoice discount (₹)</label>
                                <input id="invoice-discount" type="number" min="0" step="0.01" placeholder="0.00">
                                <span class="input-hint">Applied proportionally across taxable items before GST.</span>
                            </div>
                            <div class="form-group">
                                <label for="amount-received">Amount received</label>
                                <input id="amount-received" type="number" min="0" step="0.01" placeholder="0.00">
                            </div>
                            <div class="summary-list mt-16">
                                <div class="summary-row"><span>Balance due</span><strong id="balance-due">${money(0)}</strong></div>
                                <div class="summary-row"><span>Change to return</span><strong id="change-due">${money(0)}</strong></div>
                            </div>

                            <button type="button" class="btn btn-primary w-100 mt-16" id="save-bill">
                                <i class="fa-solid fa-floppy-disk"></i> Save invoice
                            </button>
                            <p class="input-hint mt-8">The sale, stock deduction and invoice record are committed together. A failed save leaves no partial sale.</p>
                        </div>
                    </section>

                    ${settings.upiId ? `
                        <section class="card">
                            <div class="card-header"><div><h2>UPI payment</h2><p>Receive payment to this ID</p></div></div>
                            <div class="card-body">
                                <div class="detail-list">
                                    <div><span>UPI ID</span><strong>${escapeHtml(settings.upiId)}</strong></div>
                                    <div><span>Amount</span><strong id="upi-amount">${money(0)}</strong></div>
                                </div>
                            </div>
                        </section>
                    ` : ""}
                </aside>
            </div>
        `;

        bindEvents();
        renderItems();
        updateSummary();

        const banner = document.getElementById("quote-banner");
        if (banner && quotationId) {
            banner.innerHTML = `<div class="alert alert-info mb-16"><i class="fa-solid fa-file-signature"></i><div>Converting an accepted quotation. The quotation will be marked converted only after this invoice saves successfully.</div></div>`;
        }
    }

    function bindEvents() {
        document.getElementById("clear-bill")?.addEventListener("click", clearBill);
        document.getElementById("add-product")?.addEventListener("click", addSelectedProduct);
        document.getElementById("product-select")?.addEventListener("change", updateProductPreview);
        document.getElementById("product-search")?.addEventListener("input", filterProductOptions);
        document.getElementById("invoice-discount")?.addEventListener("input", () => {
            renderItems();
            updateSummary();
        });
        document.getElementById("tax-type")?.addEventListener("change", updateSummary);
        document.getElementById("amount-received")?.addEventListener("input", updateSummary);
        document.getElementById("save-bill")?.addEventListener("click", saveBill);
    }

    function renderItems() {
        const container = document.getElementById("bill-items");
        const count = document.getElementById("item-count");
        if (!container) return;

        if (items.length === 0) {
            container.innerHTML = `
                <div class="empty-state">
                    <div class="empty-icon"><i class="fa-solid fa-cart-plus"></i></div>
                    <h3>No products in this bill</h3>
                    <p>Select a product above and choose Add. Stock is not deducted until you save.</p>
                </div>
            `;
            if (count) count.textContent = "No items added";
            return;
        }

        if (count) count.textContent = `${items.length} item${items.length === 1 ? "" : "s"} added`;

        const calculation = calculateTotals();
        container.innerHTML = `
            <div class="table-wrap">
                <table>
                    <thead>
                        <tr>
                            <th style="width:30%;">Product</th>
                            <th>Qty</th>
                            <th>Rate (₹)</th>
                            <th>Discount (₹)</th>
                            <th>GST %</th>
                            <th>Total</th>
                            <th></th>
                        </tr>
                    </thead>
                    <tbody>
                        ${items.map((item, index) => {
                            const line = calculation.lines[index] || item;
                            return `
                            <tr>
                                <td>
                                    <div class="table-stack">
                                        <strong>${escapeHtml(item.productName)}</strong>
                                        <span>${escapeHtml(item.unit)} • ${escapeHtml(String(item.stock))} available</span>
                                    </div>
                                </td>
                                <td><input class="line-item-input" type="number" min="0.01" step="0.01" max="${escapeHtml(String(item.stock))}" value="${escapeHtml(String(item.quantity))}" data-field="quantity" data-index="${index}"></td>
                                <td><input class="line-item-input" type="number" min="0" step="0.01" value="${escapeHtml(String(item.rate))}" data-field="rate" data-index="${index}"></td>
                                <td><input class="line-item-input" type="number" min="0" step="0.01" value="${escapeHtml(String(item.discount))}" data-field="discount" data-index="${index}"></td>
                                <td><input class="line-item-input" type="number" min="0" max="50" step="0.01" value="${escapeHtml(String(item.gstRate))}" data-field="gstRate" data-index="${index}"></td>
                                <td class="table-total">${money(line.total)}</td>
                                <td><button type="button" class="btn btn-sm btn-secondary btn-icon" data-remove="${index}" aria-label="Remove ${escapeHtml(item.productName)}"><i class="fa-solid fa-xmark"></i></button></td>
                            </tr>
                        `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        container.querySelectorAll("[data-field]").forEach((input) => {
            input.addEventListener("change", () => updateLine(input));
        });
        container.querySelectorAll("[data-remove]").forEach((button) => {
            button.addEventListener("click", () => {
                items.splice(Number(button.dataset.remove), 1);
                renderItems();
                updateSummary();
            });
        });
    }

    function updateLine(input) {
        const index = Number(input.dataset.index);
        const field = input.dataset.field;
        const item = items[index];
        if (!item) return;

        let value = Number(input.value);
        if (!Number.isFinite(value) || value < 0) value = 0;

        if (field === "quantity") {
            if (value <= 0) value = 0.01;
            if (value > Number(item.stock)) {
                toast(`Only ${item.stock} ${item.unit} of ${item.productName} are available.`, "warning");
                value = Number(item.stock);
            }
        }
        if (field === "gstRate") value = Math.min(50, value);
        if (field === "discount") value = Math.min(value, round2(item.quantity * item.rate));
        item[field] = value;
        renderItems();
        updateSummary();
    }

    function addSelectedProduct() {
        const select = document.getElementById("product-select");
        const productId = select?.value;
        if (!productId) {
            toast("Choose a product first.", "warning");
            return;
        }

        const product = products.find((entry) => entry.id === productId);
        if (!product) return;

        if (Number(product.quantity) <= 0) {
            toast(`${product.name} is out of stock.`, "warning");
            return;
        }

        if (items.some((item) => item.productId === productId)) {
            toast("This product is already in the bill. Change its quantity in the table.", "warning");
            return;
        }

        items.push({
            productId: product.id,
            productName: product.name,
            productCode: product.code || "",
            hsnCode: product.hsnCode || "",
            unit: product.unit || "Piece",
            stock: Number(product.quantity),
            quantity: 1,
            rate: Number(product.sellingPrice),
            discount: 0,
            gstRate: Number(product.gstRate ?? settings.defaultGstRate ?? 18)
        });

        select.value = "";
        document.getElementById("product-search").value = "";
        updateProductPreview();
        renderItems();
        updateSummary();
    }

    function updateProductPreview() {
        const select = document.getElementById("product-select");
        const product = products.find((entry) => entry.id === select?.value);
        const stockElement = document.getElementById("available-stock");
        const gstElement = document.getElementById("product-gst");
        if (!product) {
            if (stockElement) stockElement.textContent = "—";
            if (gstElement) gstElement.textContent = "—";
            return;
        }
        if (stockElement) stockElement.textContent = `${product.quantity} ${product.unit || ""}`;
        if (gstElement) gstElement.textContent = `${product.gstRate ?? 18}%`;
    }

    function filterProductOptions() {
        const search = document.getElementById("product-search").value.toLowerCase().trim();
        const select = document.getElementById("product-select");
        Array.from(select.options).forEach((option, index) => {
            if (index === 0) return;
            option.hidden = search && !option.text.toLowerCase().includes(search);
        });
    }

    function calculateTotals() {
        return calculateInvoice(items, {
            invoiceDiscount: Number(document.getElementById("invoice-discount")?.value) || 0,
            taxType: document.getElementById("tax-type")?.value || normaliseTaxType(settings.defaultTaxType),
            amountReceived: Number(document.getElementById("amount-received")?.value) || 0
        });
    }

    function updateSummary() {
        const totals = calculateTotals();
        setText("subtotal", money(totals.subtotal));
        setText("discount-total", money(totals.itemDiscountTotal));
        setText("invoice-discount-total", money(totals.invoiceDiscount));
        setText("taxable-total", money(totals.taxableAmount));
        setText("cgst-total", money(totals.cgstAmount));
        setText("sgst-total", money(totals.sgstAmount));
        setText("igst-total", money(totals.igstAmount));
        setText("grand-total", money(totals.grandTotal));
        setText("balance-due", money(totals.balanceDue));
        setText("change-due", money(totals.changeDue));
        setText("upi-amount", money(totals.grandTotal));
        const intra = totals.taxType === "intra";
        const cgstRow = document.getElementById("cgst-row");
        const sgstRow = document.getElementById("sgst-row");
        const igstRow = document.getElementById("igst-row");
        if (cgstRow) cgstRow.style.display = intra ? "" : "none";
        if (sgstRow) sgstRow.style.display = intra ? "" : "none";
        if (igstRow) igstRow.style.display = intra ? "none" : "";
        const badge = document.getElementById("payment-status-badge");
        if (badge) badge.innerHTML = statusBadge(totals.paymentStatus);
    }

    async function saveBill() {
        if (saving) return;

        const customerName = document.getElementById("customer-name")?.value.trim();
        if (!customerName) {
            toast("Enter the customer name.", "warning");
            document.getElementById("customer-name")?.focus();
            return;
        }
        if (items.length === 0) {
            toast("Add at least one product to the bill.", "warning");
            return;
        }

        for (const item of items) {
            if (Number(item.quantity) <= 0) {
                toast(`Enter a valid quantity for ${item.productName}.`, "warning");
                return;
            }
            if (Number(item.quantity) > Number(item.stock)) {
                toast(`Not enough stock for ${item.productName}.`, "warning");
                return;
            }
        }

        const billDate = document.getElementById("bill-date")?.value || todayISO();
        const totals = calculateTotals();
        const button = document.getElementById("save-bill");
        saving = true;
        setBusy(button, true, "Saving invoice…");

        try {
            const result = await createSale({
                saleId,
                customer: {
                    name: customerName,
                    phone: document.getElementById("customer-phone")?.value.trim(),
                    gstin: document.getElementById("customer-gstin")?.value.trim(),
                    address: document.getElementById("customer-address")?.value.trim()
                },
                items: items.map((item) => ({
                    productId: item.productId,
                    quantity: item.quantity,
                    rate: item.rate,
                    discount: item.discount,
                    gstRate: item.gstRate
                })),
                paymentMethod: document.getElementById("payment-method")?.value || "Cash",
                amountReceived: document.getElementById("amount-received")?.value || 0,
                invoiceDiscount: totals.invoiceDiscount,
                taxType: totals.taxType,
                billDate,
                notes: document.getElementById("bill-notes")?.value || "",
                quotationId
            });

            toast(`Invoice ${result.invoiceNumber} saved. Stock updated.`);
            if (result.customerDirectoryConflict === true) {
                toast("Customer directory was not updated because of a phone reservation conflict. It needs attention.", "warning");
            }
            const savedSale = result.sale;
            resetBill();
            try {
                [products, settings] = await Promise.all([
                    listProducts({ includeInactive: false, max: 500 }),
                    getSettings()
                ]);
                renderPage();
                await loadRecentInvoices();
            } catch (refreshError) {
                // The invoice is already committed; a stale catalog must not
                // turn a successful sale into an apparent failure.
                console.error(refreshError);
                toast("Invoice saved, but the product list could not refresh. Reload before creating another bill.", "warning");
                await loadRecentInvoices().catch(() => {});
            }
            showSavedInvoice(savedSale);
        } catch (error) {
            console.error(error);
            toast(firestoreErrorMessage(error), "error");
        } finally {
            saving = false;
            setBusy(button, false);
        }
    }

    function resetBill() {
        items = [];
        quotationId = null;
        saleId = newId();
        const clear = (id, value = "") => {
            const element = document.getElementById(id);
            if (element) element.value = value;
        };
        clear("customer-name");
        clear("customer-phone");
        clear("customer-gstin");
        clear("customer-address");
        clear("bill-notes");
        clear("amount-received");
        clear("invoice-discount");
        clear("product-search");
        clear("product-select");
        clear("bill-date", todayISO());
        const taxType = document.getElementById("tax-type");
        if (taxType) taxType.value = normaliseTaxType(settings?.defaultTaxType);
        const banner = document.getElementById("quote-banner");
        if (banner) banner.innerHTML = "";
        window.history.replaceState({}, "", "billing.html");
        renderItems();
        updateSummary();
        updateProductPreview();
    }

    async function clearBill() {
        if (items.length === 0) return;
        const confirmed = await confirmDialog({
            title: "Clear this bill?",
            message: "All products and customer details in the current bill will be removed. No sale has been saved yet.",
            confirmText: "Clear bill",
            danger: true
        });
        if (confirmed) resetBill();
    }

    function showSavedInvoice(sale) {
        const modal = openModal({
            title: "Invoice saved",
            body: `
                <div class="alert alert-success mb-16"><i class="fa-solid fa-circle-check"></i><div>The sale and stock movement were saved together successfully.</div></div>
                <div class="detail-list">
                    <div><span>Invoice</span><strong>${escapeHtml(sale.invoiceNumber)}</strong></div>
                    <div><span>Grand total</span><strong>${money(sale.grandTotal)}</strong></div>
                    <div><span>Payment status</span><strong>${statusBadge(sale.paymentStatus)}</strong></div>
                    <div><span>Balance due</span><strong>${money(sale.balanceDue)}</strong></div>
                </div>
            `,
            footer: `
                <button type="button" class="btn btn-secondary" data-close>New bill</button>
                <button type="button" class="btn btn-secondary" data-whatsapp><i class="fa-brands fa-whatsapp"></i> WhatsApp</button>
                <button type="button" class="btn btn-primary" data-print><i class="fa-solid fa-print"></i> Print / Save PDF</button>
            `,
            size: "sm"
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
    }

    async function loadQuoteFromUrl() {
        const quoteId = pageParam("quote");
        if (!quoteId) return;

        try {
            const quote = await getQuotation(quoteId);
            if (quote.status === "converted") {
                toast("This quotation has already been converted to an invoice.", "warning");
                return;
            }
            if (["cancelled", "rejected"].includes(quote.status)) {
                toast("This quotation cannot be converted.", "warning");
                return;
            }

            quotationId = quoteId;
            document.getElementById("customer-name").value = quote.customer?.name || "";
            document.getElementById("customer-phone").value = quote.customer?.phone || "";
            document.getElementById("customer-gstin").value = quote.customer?.gstin || "";
            document.getElementById("customer-address").value = quote.customer?.address || "";
            document.getElementById("bill-notes").value = quote.notes || "";

            items = (quote.items || []).map((item) => {
                const product = products.find((entry) => entry.id === item.productId);
                return {
                    productId: item.productId,
                    productName: item.productName,
                    productCode: item.productCode || "",
                    hsnCode: item.hsnCode || "",
                    unit: item.unit || "Piece",
                    stock: Number(product?.quantity ?? 0),
                    quantity: Number(item.quantity) || 1,
                    rate: Number(item.rate) || 0,
                    discount: Number(item.discount) || 0,
                    gstRate: Number(item.gstRate) || 0
                };
            });

            renderItems();
            updateSummary();
            document.getElementById("quote-banner").innerHTML = `
                <div class="alert alert-info mb-16">
                    <i class="fa-solid fa-file-signature"></i>
                    <div>Quotation <strong>${escapeHtml(quote.quotationNumber || "")}</strong> loaded. Saving this invoice converts the quotation atomically.</div>
                </div>
            `;
        } catch (error) {
            toast(firestoreErrorMessage(error), "error");
        }
    }

    async function loadRecentInvoices() {
        const container = document.getElementById("recent-invoices");
        if (!container) return;
        try {
            const sales = (await listSales({ max: 8 })).slice(0, 8);
            if (sales.length === 0) {
                container.innerHTML = `
                    <div class="empty-state" style="padding:30px 18px;">
                        <div class="empty-icon"><i class="fa-solid fa-file-invoice"></i></div>
                        <h3>No invoices yet</h3>
                        <p>Saved invoices will appear here.</p>
                    </div>
                `;
                return;
            }
            container.innerHTML = `
                <div class="table-wrap">
                    <table>
                        <thead><tr><th>Invoice</th><th>Customer</th><th>Date</th><th>Total</th><th>Status</th></tr></thead>
                        <tbody>
                            ${sales.map((sale) => `
                                <tr>
                                    <td><a href="invoice.html?id=${encodeURIComponent(sale.id)}"><strong>${escapeHtml(sale.invoiceNumber)}</strong></a></td>
                                    <td>${escapeHtml(sale.customer?.name || "—")}</td>
                                    <td class="nowrap">${formatDate(sale.billDate)}</td>
                                    <td class="table-total">${money(sale.grandTotal)}</td>
                                    <td>${statusBadge(sale.status === "cancelled" ? "cancelled" : sale.paymentStatus)}</td>
                                </tr>
                            `).join("")}
                        </tbody>
                    </table>
                </div>
            `;
        } catch (error) {
            container.innerHTML = `<div class="alert alert-error" style="margin:16px;"><i class="fa-solid fa-circle-exclamation"></i><div>${escapeHtml(firestoreErrorMessage(error))}</div></div>`;
        }
    }

    function setText(id, value) {
        const element = document.getElementById(id);
        if (element) element.textContent = value;
    }

    function newId() {
        return crypto.randomUUID ? crypto.randomUUID() : `sale-${Date.now()}-${Math.random().toString(16).slice(2)}`;
    }
}
