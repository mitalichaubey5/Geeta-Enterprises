// ============================================================
// Customer directory
// ============================================================

import { requireOwner } from "./auth.js";
import { renderShell, pageHeader } from "./layout.js";
import { api, apiErrorMessage } from "./api.js";
import {
    escapeHtml,
    normalisePhone,
    openModal,
    toast,
    setBusy,
    loadingState,
    tableEmpty
} from "./ui.js";

const PAGE_SIZE = 100;

const session = await requireOwner();
if (session) {
    const content = renderShell({
        active: "customers",
        title: "Customers",
        subtitle: "Maintain customer details for your shop directory.",
        actions: `<button class="btn btn-primary" id="add-customer"><i class="fa-solid fa-user-plus"></i> Add customer</button>`
    });

    let customers = [];
    let search = "";
    let page = 0;
    let total = 0;
    let hasMore = false;
    let loading = false;

    document.getElementById("add-customer")?.addEventListener("click", () => openCustomerModal());

    content.innerHTML = loadingState("Loading customers…");
    loadCustomers();

    async function loadCustomers({ append = false } = {}) {
        if (loading) return;
        loading = true;

        const loadMore = document.getElementById("load-more-customers");
        if (loadMore) loadMore.disabled = true;

        try {
            const result = await api.listCustomersPage({ page, size: PAGE_SIZE });
            const rows = Array.isArray(result)
                ? result
                : Array.isArray(result?.items) ? result.items : [];

            customers = append ? customers.concat(rows) : rows;
            total = Array.isArray(result) ? customers.length : Number(result?.total ?? customers.length);
            hasMore = Array.isArray(result) ? false : Boolean(result?.hasMore);
            renderPage();
        } catch (error) {
            console.error(error);
            if (append) {
                page = Math.max(0, page - 1);
                const retryButton = document.getElementById("load-more-customers");
                if (retryButton) retryButton.disabled = false;
                toast(apiErrorMessage(error), "error");
                return;
            }
            showLoadError(error);
        } finally {
            loading = false;
        }
    }

    function showLoadError(error) {
        content.innerHTML = `
            <div class="alert alert-error">
                <i class="fa-solid fa-circle-exclamation"></i>
                <div>
                    <strong>Customers could not load.</strong><br>${escapeHtml(apiErrorMessage(error))}
                    <div class="mt-16">
                        <button type="button" class="btn btn-sm btn-secondary" id="retry-customers">
                            <i class="fa-solid fa-rotate-right"></i> Retry
                        </button>
                    </div>
                </div>
            </div>
        `;
        document.getElementById("retry-customers")?.addEventListener("click", () => {
            content.innerHTML = loadingState("Loading customers…");
            loadCustomers();
        });
    }

    function matchesSearch(customer) {
        const term = search.trim().toLowerCase();
        if (!term) return true;

        const name = String(customer.name || "").toLowerCase();
        const phone = String(customer.phone || "");
        const numericTerm = normalisePhone(term);

        return name.includes(term)
            || phone.includes(term)
            || (numericTerm.length > 0 && normalisePhone(phone).includes(numericTerm));
    }

    function filteredCustomers() {
        return customers.filter(matchesSearch);
    }

    function renderPage() {
        content.innerHTML = `
            ${pageHeader({
                eyebrow: "Customer directory",
                title: "Customers",
                description: "Add, find and update customer records. Phone numbers are kept unique per shop.",
                actions: `<button class="btn btn-primary" id="add-customer-list"><i class="fa-solid fa-user-plus"></i> Add customer</button>`
            })}

            <section class="card">
                <div class="card-header">
                    <div>
                        <h2>Customer records</h2>
                        <p id="customer-count"></p>
                    </div>
                </div>
                <div class="card-body">
                    <div class="search-box mb-16">
                        <i class="fa-solid fa-magnifying-glass"></i>
                        <input type="search" id="customer-search" placeholder="Search by name or phone" value="${escapeHtml(search)}">
                    </div>
                    <div class="table-wrap">
                        <table>
                            <thead>
                                <tr>
                                    <th>Name</th>
                                    <th>Phone</th>
                                    <th>GSTIN</th>
                                    <th>Address</th>
                                    <th>Action</th>
                                </tr>
                            </thead>
                            <tbody id="customer-rows"></tbody>
                        </table>
                    </div>
                    <p class="input-hint mt-8" id="customer-search-hint"></p>
                    ${hasMore ? `
                        <button type="button" class="btn btn-secondary w-100 mt-16" id="load-more-customers">
                            <i class="fa-solid fa-chevron-down"></i> Load more customers
                        </button>
                    ` : ""}
                </div>
            </section>
        `;

        document.getElementById("customer-search")?.addEventListener("input", (event) => {
            search = event.target.value;
            renderRows();
        });
        document.getElementById("add-customer-list")?.addEventListener("click", () => openCustomerModal());
        document.getElementById("customer-rows")?.addEventListener("click", (event) => {
            const button = event.target.closest("[data-edit-customer]");
            if (!button) return;
            const customer = customers.find((item) => item.id === button.dataset.editCustomer);
            if (customer) openCustomerModal(customer);
        });
        document.getElementById("load-more-customers")?.addEventListener("click", () => {
            if (loading) return;
            page += 1;
            loadCustomers({ append: true });
        });

        renderRows();
    }

    function renderRows() {
        const rows = filteredCustomers();
        const count = document.getElementById("customer-count");
        const body = document.getElementById("customer-rows");
        const hint = document.getElementById("customer-search-hint");
        if (!body) return;

        if (count) {
            count.textContent = `${rows.length} shown of ${customers.length} loaded (${total} total)`;
        }
        if (hint) {
            hint.textContent = search.trim() && customers.length < total
                ? "Search covers loaded customers. Use Load more to include the rest."
                : "";
        }

        body.innerHTML = rows.map((customer) => `
            <tr>
                <td><strong>${escapeHtml(customer.name || "—")}</strong></td>
                <td>${escapeHtml(customer.phone || "—")}</td>
                <td>${escapeHtml(customer.gstin || "—")}</td>
                <td>${escapeHtml(customer.address || "—")}</td>
                <td>
                    <button type="button" class="btn btn-sm btn-secondary" data-edit-customer="${escapeHtml(customer.id)}">
                        <i class="fa-solid fa-pen"></i> Edit
                    </button>
                </td>
            </tr>
        `).join("") || tableEmpty(
            5,
            customers.length ? "No loaded customers match your search." : "No customers yet. Add your first customer."
        );
    }

    function openCustomerModal(customer = null) {
        const editing = Boolean(customer);
        const body = `
            <form id="customer-form" novalidate>
                <div class="form-grid">
                    <div class="form-group span-2">
                        <label for="customer-name">Customer name</label>
                        <input id="customer-name" maxlength="120" autocomplete="off"
                               value="${escapeHtml(customer?.name || "")}" placeholder="Person or business name">
                    </div>
                    <div class="form-group">
                        <label for="customer-phone">Mobile number</label>
                        <input id="customer-phone" type="tel" maxlength="30" autocomplete="off"
                               value="${escapeHtml(customer?.phone || "")}" placeholder="Mobile number">
                    </div>
                    <div class="form-group">
                        <label for="customer-gstin">GSTIN</label>
                        <input id="customer-gstin" maxlength="30" autocomplete="off"
                               value="${escapeHtml(customer?.gstin || "")}" placeholder="Optional">
                    </div>
                    <div class="form-group span-2">
                        <label for="customer-address">Address</label>
                        <textarea id="customer-address" maxlength="300" placeholder="Optional">${escapeHtml(customer?.address || "")}</textarea>
                    </div>
                </div>
                <p class="input-hint mt-8">Enter a name, a phone number, or both.</p>
            </form>
        `;
        const footer = `
            <button type="button" class="btn btn-secondary" data-cancel>Cancel</button>
            <button type="button" class="btn btn-primary" data-save>
                <i class="fa-solid fa-floppy-disk"></i> Save customer
            </button>
        `;
        const modal = openModal({
            title: editing ? "Edit customer" : "Add customer",
            body,
            footer
        });
        const form = modal.element.querySelector("#customer-form");
        const saveButton = modal.element.querySelector("[data-save]");

        modal.element.querySelector("[data-cancel]")?.addEventListener("click", modal.close);
        saveButton?.addEventListener("click", () => saveCustomer(modal, saveButton, form, customer));
        form?.addEventListener("submit", (event) => {
            event.preventDefault();
            saveCustomer(modal, saveButton, form, customer);
        });
    }

    async function saveCustomer(modal, saveButton, form, customer) {
        if (!form || saveButton?.disabled) return;

        const values = {
            name: form.querySelector("#customer-name").value.trim(),
            phone: normalisePhone(form.querySelector("#customer-phone").value),
            gstin: form.querySelector("#customer-gstin").value.trim(),
            address: form.querySelector("#customer-address").value.trim()
        };

        if (!values.name && !values.phone) {
            toast("Enter a customer name, a phone number, or both.", "warning");
            form.querySelector("#customer-name").focus();
            return;
        }

        let body = values;
        if (customer) {
            const changed = {};
            for (const [key, value] of Object.entries(values)) {
                const original = key === "phone"
                    ? normalisePhone(customer.phone || "")
                    : String(customer[key] || "").trim();
                if (value !== original) {
                    changed[key] = value;
                }
            }
            if (Object.keys(changed).length === 0) {
                modal.close();
                toast("No changes to save.");
                return;
            }
            body = changed;
        }

        setBusy(saveButton, true, "Saving…");
        try {
            if (customer) {
                await api.updateCustomer(customer.id, body);
            } else {
                await api.createCustomer(body);
            }
            modal.close();
            toast("Customer saved.");
            page = 0;
            await loadCustomers();
        } catch (error) {
            toast(apiErrorMessage(error), "error");
        } finally {
            setBusy(saveButton, false);
        }
    }
}
