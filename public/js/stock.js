// ============================================================
// Inventory management
// ============================================================

import { requireOwner } from "./auth.js";
import { renderShell, pageHeader } from "./layout.js";
import {
    listProducts,
    listStockHistory,
    createProduct,
    updateProduct,
    adjustStock,
    setProductActive,
    PRODUCT_CATEGORIES,
    UNITS,
    firestoreErrorMessage
} from "./data.js";
import {
    escapeHtml,
    money,
    formatDateTime,
    statusBadge,
    openModal,
    confirmDialog,
    toast,
    setBusy,
    emptyState,
    loadingState,
    tableEmpty
} from "./ui.js";

const session = await requireOwner();
if (session) {
    const content = renderShell({
        active: "inventory",
        title: "Inventory",
        subtitle: "Manage glass, aluminium, hardware and stock movements.",
        actions: `<button class="btn btn-primary" id="add-product"><i class="fa-solid fa-plus"></i> Add product</button>`
    });

    let products = [];
    let history = [];
    let showArchived = false;
    let search = "";
    let category = "all";
    let sort = "name";

    content.innerHTML = loadingState("Loading inventory…");
    load();

    async function load() {
        try {
            const [productData, historyData] = await Promise.all([
                listProducts({ includeInactive: true, max: 500 }),
                listStockHistory({ max: 80 })
            ]);
            products = productData;
            history = historyData;
            render();
        } catch (error) {
            console.error(error);
            content.innerHTML = `
                <div class="alert alert-error">
                    <i class="fa-solid fa-circle-exclamation"></i>
                    <div><strong>Inventory could not load.</strong><br>${escapeHtml(firestoreErrorMessage(error))}</div>
                </div>
            `;
        }
    }

    function render() {
        const activeProducts = products.filter((product) => product.active !== false);
        const lowStock = activeProducts.filter((product) => Number(product.quantity) <= Number(product.minimumStock));
        const outOfStock = activeProducts.filter((product) => Number(product.quantity) <= 0);
        const stockValue = activeProducts.reduce((sum, product) => sum + (Number(product.quantity) * Number(product.purchasePrice)), 0);

        content.innerHTML = `
            ${pageHeader({
                eyebrow: "Stock control",
                title: "Inventory",
                description: "Keep product details accurate and every stock movement traceable.",
                actions: `<button class="btn btn-primary" id="add-product-top"><i class="fa-solid fa-plus"></i> Add product</button>`
            })}

            <section class="kpi-grid">
                ${kpi("Total products", String(activeProducts.length), "fa-boxes-stacked", "teal", "Active items")}
                ${kpi("Low stock", String(lowStock.length), "fa-triangle-exclamation", lowStock.length ? "amber" : "green", "At or below minimum")}
                ${kpi("Out of stock", String(outOfStock.length), "fa-ban", outOfStock.length ? "red" : "green", "Needs restocking")}
                ${kpi("Stock value (cost)", money(stockValue), "fa-indian-rupee-sign", "blue", "Quantity × purchase price")}
            </section>

            <section class="card">
                <div class="card-header">
                    <div>
                        <h2>Product catalogue</h2>
                        <p>${escapeHtml(String(activeProducts.length))} active product${activeProducts.length === 1 ? "" : "s"}</p>
                    </div>
                    <div class="toolbar-group">
                        <label class="flex gap-8" style="align-items:center;font-size:10px;color:var(--muted);">
                            <input type="checkbox" id="show-archived" ${showArchived ? "checked" : ""}>
                            Show archived
                        </label>
                    </div>
                </div>
                <div class="card-body">
                    <div class="toolbar">
                        <div class="search-box">
                            <i class="fa-solid fa-magnifying-glass"></i>
                            <input type="search" id="product-search" placeholder="Search name, code or supplier" value="${escapeHtml(search)}">
                        </div>
                        <div class="toolbar-group">
                            <select id="category-filter" aria-label="Filter by category">
                                <option value="all">All categories</option>
                                ${PRODUCT_CATEGORIES.map((item) => `<option value="${item}" ${category === item ? "selected" : ""}>${item}</option>`).join("")}
                            </select>
                            <select id="sort-filter" aria-label="Sort products">
                                <option value="name" ${sort === "name" ? "selected" : ""}>Name A–Z</option>
                                <option value="quantity" ${sort === "quantity" ? "selected" : ""}>Lowest stock</option>
                                <option value="price" ${sort === "price" ? "selected" : ""}>Highest selling price</option>
                                <option value="category" ${sort === "category" ? "selected" : ""}>Category</option>
                            </select>
                        </div>
                    </div>
                    ${renderProductTable()}
                </div>
            </section>

            <section class="card section-gap" id="history">
                <div class="card-header">
                    <div>
                        <h2>Stock movement history</h2>
                        <p>Opening stock, sales, cancellations and manual adjustments</p>
                    </div>
                    <span class="badge badge-neutral">${escapeHtml(String(history.length))} recent records</span>
                </div>
                <div class="card-body card-body-tight">
                    ${renderHistory()}
                </div>
            </section>
        `;

        bindEvents();
    }

    function renderProductTable() {
        const filtered = products
            .filter((product) => showArchived || product.active !== false)
            .filter((product) => category === "all" || product.category === category)
            .filter((product) => {
                if (!search) return true;
                const haystack = `${product.name} ${product.code} ${product.supplierName} ${product.category}`.toLowerCase();
                return haystack.includes(search.toLowerCase());
            })
            .sort((a, b) => {
                if (sort === "quantity") return Number(a.quantity) - Number(b.quantity);
                if (sort === "price") return Number(b.sellingPrice) - Number(a.sellingPrice);
                if (sort === "category") return String(a.category).localeCompare(String(b.category)) || String(a.name).localeCompare(String(b.name));
                return String(a.name).localeCompare(String(b.name));
            });

        if (filtered.length === 0) {
            return emptyState(
                "fa-boxes-stacked",
                search || category !== "all" ? "No matching products" : "No products yet",
                search || category !== "all" ? "Try a different search or category filter." : "Add your first product to start billing and tracking stock.",
                search || category !== "all" ? "" : `<button class="btn btn-primary" data-add-product><i class="fa-solid fa-plus"></i> Add product</button>`
            );
        }

        return `
            <div class="table-wrap">
                <table>
                    <thead>
                        <tr>
                            <th>Product</th>
                            <th>Category</th>
                            <th>Stock</th>
                            <th>Minimum</th>
                            <th>Purchase</th>
                            <th>Selling</th>
                            <th>Status</th>
                            <th>Actions</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${filtered.map((product) => {
                            const quantity = Number(product.quantity);
                            const minimum = Number(product.minimumStock);
                            const archived = product.active === false;
                            return `
                                <tr>
                                    <td>
                                        <div class="table-product">
                                            <div class="product-thumb">${escapeHtml(initialsOf(product.name))}</div>
                                            <div>
                                                <strong>${escapeHtml(product.name)}</strong>
                                                <span>${escapeHtml(product.code || product.unit || "No code")}${product.hsnCode ? ` • HSN ${escapeHtml(product.hsnCode)}` : ""}</span>
                                            </div>
                                        </div>
                                    </td>
                                    <td>${escapeHtml(product.category)}<br><span class="text-muted" style="font-size:10px;">${escapeHtml(product.unit || "")}</span></td>
                                    <td class="table-number">${escapeHtml(String(quantity))}</td>
                                    <td class="table-number">${escapeHtml(String(minimum))}</td>
                                    <td class="table-number">${money(product.purchasePrice)}</td>
                                    <td class="table-number">${money(product.sellingPrice)}</td>
                                    <td>${archived ? statusBadge("Archived") : statusBadge(quantity <= 0 ? "Out of stock" : quantity <= minimum ? "Low stock" : "In stock")}</td>
                                    <td>
                                        <div class="table-actions">
                                            <button class="btn btn-sm btn-secondary" data-edit="${escapeHtml(product.id)}" title="Edit product"><i class="fa-solid fa-pen"></i></button>
                                            <button class="btn btn-sm btn-secondary" data-adjust="${escapeHtml(product.id)}" title="Adjust stock"><i class="fa-solid fa-arrow-up-down"></i></button>
                                            ${archived
                                                ? `<button class="btn btn-sm btn-secondary" data-restore="${escapeHtml(product.id)}" title="Restore product"><i class="fa-solid fa-rotate-left"></i></button>`
                                                : `<button class="btn btn-sm btn-secondary" data-archive="${escapeHtml(product.id)}" title="Archive product"><i class="fa-solid fa-box-archive"></i></button>`}
                                        </div>
                                    </td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;
    }

    function renderHistory() {
        if (history.length === 0) {
            return emptyState("fa-clock-rotate-left", "No stock movements yet", "Opening stock and every sale or adjustment will be recorded here.");
        }

        return `
            <div class="table-wrap">
                <table>
                    <thead>
                        <tr><th>Product</th><th>Type</th><th>Change</th><th>Stock after</th><th>Reason</th><th>Date</th></tr>
                    </thead>
                    <tbody>
                        ${history.map((record) => `
                            <tr>
                                <td><strong>${escapeHtml(record.productName || "—")}</strong></td>
                                <td>${escapeHtml(record.type || "—")}</td>
                                <td class="table-number ${Number(record.quantityChange) < 0 ? "text-danger" : "text-success"}">${Number(record.quantityChange) > 0 ? "+" : ""}${escapeHtml(String(record.quantityChange))}</td>
                                <td class="table-number">${escapeHtml(String(record.newQuantity ?? "—"))}</td>
                                <td>${escapeHtml(record.reason || "—")}</td>
                                <td class="nowrap">${formatDateTime(record.createdAt)}</td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>
        `;
    }

    function bindEvents() {
        document.getElementById("add-product")?.addEventListener("click", () => openProductForm());
        document.getElementById("add-product-top")?.addEventListener("click", () => openProductForm());

        const searchInput = document.getElementById("product-search");
        searchInput?.addEventListener("input", () => {
            search = searchInput.value.trim();
            const tableContainer = searchInput.closest(".card-body");
            const tableWrap = tableContainer.querySelector(".table-wrap, .empty-state");
            if (tableWrap) tableWrap.outerHTML = renderProductTable();
            bindProductActions();
        });

        document.getElementById("category-filter")?.addEventListener("change", (event) => {
            category = event.target.value;
            render();
        });

        document.getElementById("sort-filter")?.addEventListener("change", (event) => {
            sort = event.target.value;
            render();
        });

        document.getElementById("show-archived")?.addEventListener("change", (event) => {
            showArchived = event.target.checked;
            render();
        });

        bindProductActions();
    }

    function bindProductActions() {
        document.querySelectorAll("[data-add-product]").forEach((button) => {
            button.addEventListener("click", () => openProductForm());
        });
        document.querySelectorAll("[data-edit]").forEach((button) => {
            button.addEventListener("click", () => {
                const product = products.find((item) => item.id === button.dataset.edit);
                if (product) openProductForm(product);
            });
        });
        document.querySelectorAll("[data-adjust]").forEach((button) => {
            button.addEventListener("click", () => {
                const product = products.find((item) => item.id === button.dataset.adjust);
                if (product) openAdjustForm(product);
            });
        });
        document.querySelectorAll("[data-archive]").forEach((button) => {
            button.addEventListener("click", () => archiveProduct(button.dataset.archive));
        });
        document.querySelectorAll("[data-restore]").forEach((button) => {
            button.addEventListener("click", () => restoreProduct(button.dataset.restore));
        });
    }

    function openProductForm(product = null) {
        const editing = Boolean(product);
        const value = (field, fallback = "") => escapeHtml(product?.[field] ?? fallback);
        const body = document.createElement("form");
        body.id = "product-form";
        body.innerHTML = `
            <div class="form-grid">
                <div class="form-group span-2">
                    <label for="p-name">Product name *</label>
                    <input id="p-name" name="name" value="${value("name")}" placeholder="e.g. 12mm clear glass" required>
                </div>
                <div class="form-group">
                    <label for="p-code">Product code</label>
                    <input id="p-code" name="code" value="${value("code")}" placeholder="Internal code">
                </div>
                <div class="form-group">
                    <label for="p-category">Category *</label>
                    <select id="p-category" name="category" required>
                        ${options(PRODUCT_CATEGORIES, product?.category || "Glass")}
                    </select>
                </div>
                <div class="form-group">
                    <label for="p-unit">Unit *</label>
                    <select id="p-unit" name="unit" required>
                        ${options(UNITS, product?.unit || "Piece")}
                    </select>
                </div>
                <div class="form-group">
                    <label for="p-hsn">HSN code</label>
                    <input id="p-hsn" name="hsnCode" value="${value("hsnCode")}" placeholder="HSN / SAC">
                </div>
                <div class="form-group">
                    <label for="p-quantity">Available quantity *</label>
                    <input id="p-quantity" name="quantity" type="number" min="0" step="0.01" value="${value("quantity", "0")}" required>
                </div>
                <div class="form-group">
                    <label for="p-minimum">Minimum stock *</label>
                    <input id="p-minimum" name="minimumStock" type="number" min="0" step="0.01" value="${value("minimumStock", "0")}" required>
                </div>
                <div class="form-group">
                    <label for="p-purchase">Purchase price (₹) *</label>
                    <input id="p-purchase" name="purchasePrice" type="number" min="0" step="0.01" value="${value("purchasePrice", "0")}" required>
                </div>
                <div class="form-group">
                    <label for="p-selling">Selling price (₹) *</label>
                    <input id="p-selling" name="sellingPrice" type="number" min="0" step="0.01" value="${value("sellingPrice", "0")}" required>
                </div>
                <div class="form-group">
                    <label for="p-gst">GST rate (%)</label>
                    <input id="p-gst" name="gstRate" type="number" min="0" max="50" step="0.01" value="${value("gstRate", "18")}">
                </div>
                <div class="form-group">
                    <label for="p-supplier">Supplier name</label>
                    <input id="p-supplier" name="supplierName" value="${value("supplierName")}" placeholder="Supplier or vendor">
                </div>
                <div class="form-group">
                    <label for="p-supplier-phone">Supplier phone</label>
                    <input id="p-supplier-phone" name="supplierPhone" value="${value("supplierPhone")}" placeholder="Phone number">
                </div>
                <div class="form-group span-2">
                    <label for="p-description">Description</label>
                    <textarea id="p-description" name="description" placeholder="Size, finish, thickness or other details">${value("description")}</textarea>
                </div>
                ${editing ? `
                    <div class="form-group span-2">
                        <label for="p-stock-reason">Reason for stock change (if quantity changed)</label>
                        <input id="p-stock-reason" name="stockReason" placeholder="e.g. Physical stock count correction">
                        <span class="input-hint">The change is recorded in stock history. Product prices are never changed by a bill.</span>
                    </div>
                ` : ""}
            </div>
        `;

        const footer = `
            <button type="button" class="btn btn-secondary" data-cancel>Cancel</button>
            <button type="button" class="btn btn-primary" data-save>${editing ? "Save changes" : "Add product"}</button>
        `;
        const modal = openModal({
            title: editing ? "Edit product" : "Add product",
            body,
            footer,
            size: "lg"
        });

        modal.element.querySelector("[data-cancel]").addEventListener("click", modal.close);
        const saveButton = modal.element.querySelector("[data-save]");
        saveButton.addEventListener("click", async () => {
            const form = modal.element.querySelector("#product-form");
            if (!form.reportValidity()) return;

            const data = Object.fromEntries(new FormData(form).entries());
            if (editing && Number(data.quantity) !== Number(product.quantity) && !String(data.stockReason || "").trim()) {
                toast("Add a reason for the stock change.", "warning");
                modal.element.querySelector("#p-stock-reason")?.focus();
                return;
            }

            setBusy(saveButton, true, "Saving…");
            try {
                if (editing) {
                    await updateProduct(product.id, data);
                    toast("Product updated.");
                } else {
                    await createProduct(data);
                    toast("Product added.");
                }
                modal.close();
                await load();
            } catch (error) {
                console.error(error);
                toast(firestoreErrorMessage(error), "error");
            } finally {
                setBusy(saveButton, false);
            }
        });
    }

    function openAdjustForm(product) {
        const body = document.createElement("form");
        body.id = "stock-adjust-form";
        body.innerHTML = `
            <div class="alert alert-info" style="margin-bottom:16px;">
                <i class="fa-solid fa-circle-info"></i>
                <div>Current stock: <strong>${escapeHtml(String(product.quantity))} ${escapeHtml(product.unit || "")}</strong>. Negative stock is not allowed.</div>
            </div>
            <div class="form-grid">
                <div class="form-group">
                    <label for="a-type">Movement type</label>
                    <select id="a-type" name="type">
                        <option value="purchase">Purchase / restock</option>
                        <option value="adjustment">Stock adjustment</option>
                        <option value="return">Customer return</option>
                        <option value="damage">Damage / loss</option>
                    </select>
                </div>
                <div class="form-group">
                    <label for="a-change">Quantity change *</label>
                    <input id="a-change" name="quantityChange" type="number" step="0.01" placeholder="e.g. 10 or -2" required>
                    <span class="input-hint">Use a positive number to add stock, negative to remove.</span>
                </div>
                <div class="form-group span-2">
                    <label for="a-reason">Reason *</label>
                    <input id="a-reason" name="reason" placeholder="Required audit note" required>
                </div>
            </div>
        `;
        const footer = `
            <button type="button" class="btn btn-secondary" data-cancel>Cancel</button>
            <button type="button" class="btn btn-primary" data-save>Update stock</button>
        `;
        const modal = openModal({ title: `Adjust stock — ${product.name}`, body, footer });
        modal.element.querySelector("[data-cancel]").addEventListener("click", modal.close);
        const saveButton = modal.element.querySelector("[data-save]");
        saveButton.addEventListener("click", async () => {
            const form = modal.element.querySelector("#stock-adjust-form");
            if (!form.reportValidity()) return;
            const data = Object.fromEntries(new FormData(form).entries());
            setBusy(saveButton, true, "Updating…");
            try {
                await adjustStock({
                    productId: product.id,
                    quantityChange: data.quantityChange,
                    reason: data.reason,
                    type: data.type
                });
                modal.close();
                toast("Stock updated and recorded.");
                await load();
            } catch (error) {
                console.error(error);
                toast(firestoreErrorMessage(error), "error");
            } finally {
                setBusy(saveButton, false);
            }
        });
    }

    async function archiveProduct(productId) {
        const product = products.find((item) => item.id === productId);
        if (!product) return;
        const confirmed = await confirmDialog({
            title: "Archive product?",
            message: `${product.name} will be hidden from billing and inventory lists. Existing invoices and stock history are kept.`,
            confirmText: "Archive product",
            danger: true
        });
        if (!confirmed) return;
        try {
            await setProductActive(productId, false);
            toast("Product archived.");
            await load();
        } catch (error) {
            toast(firestoreErrorMessage(error), "error");
        }
    }

    async function restoreProduct(productId) {
        try {
            await setProductActive(productId, true);
            toast("Product restored.");
            await load();
        } catch (error) {
            toast(firestoreErrorMessage(error), "error");
        }
    }

    function options(values, selected) {
        return values.map((item) => `<option value="${escapeHtml(item)}" ${item === selected ? "selected" : ""}>${escapeHtml(item)}</option>`).join("");
    }

    function initialsOf(name) {
        return String(name || "P").trim().split(/\s+/).slice(0, 2).map((part) => part.charAt(0).toUpperCase()).join("");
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
