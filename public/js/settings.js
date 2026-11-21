// ============================================================
// Shop settings and owner account
// ============================================================

import { requireOwner, getSession, requestPasswordReset, authErrorMessage } from "./auth.js";
import { renderShell, pageHeader } from "./layout.js";
import { ensureSettings, saveSettings, firestoreErrorMessage } from "./data.js";
import {
    escapeHtml,
    isValidPhone,
    isValidGstin,
    toast,
    setBusy
} from "./ui.js";

const session = await requireOwner();
if (session) {
    const content = renderShell({
        active: "settings",
        title: "Settings",
        subtitle: "Shop details, invoice numbering and payment information.",
        actions: `<button class="btn btn-primary" id="save-settings-top"><i class="fa-solid fa-floppy-disk"></i> Save settings</button>`
    });

    let settings = null;

    content.innerHTML = `
        <div class="loading-state" role="status"><span class="spinner"></span><span>Loading settings…</span></div>
    `;
    initialise();

    async function initialise() {
        try {
            settings = await ensureSettings();
            renderPage();
        } catch (error) {
            console.error(error);
            content.innerHTML = `
                <div class="alert alert-error" role="alert">
                    <i class="fa-solid fa-circle-exclamation"></i>
                    <div><strong>Settings could not load.</strong><br>${escapeHtml(firestoreErrorMessage(error))}</div>
                </div>
            `;
        }
    }

    function renderPage() {
        const owner = getSession().owner;
        const user = getSession().user;
        const safeLogo = /^https?:\/\//i.test(String(settings.logoUrl || "")) ? settings.logoUrl : "";

        content.innerHTML = `
            ${pageHeader({
                eyebrow: "Configuration",
                title: "Shop settings",
                description: "These values appear on invoices, quotations and the dashboard.",
                actions: `<button class="btn btn-primary" id="save-settings"><i class="fa-solid fa-floppy-disk"></i> Save settings</button>`
            })}

            <div class="grid grid-2">
                <section class="card">
                    <div class="card-header">
                        <div><h2>Shop identity</h2><p>Printed on every invoice and quotation</p></div>
                    </div>
                    <form id="settings-form">
                        <div class="settings-section">
                            <h3>Business details</h3>
                            <p>Keep the name and contact details accurate for customer documents.</p>
                            <div class="form-grid">
                                <div class="form-group span-2">
                                    <label for="s-shop-name">Shop name *</label>
                                    <input id="s-shop-name" value="${escapeHtml(settings.shopName || "")}" required maxlength="80">
                                </div>
                                <div class="form-group span-2">
                                    <label for="s-tagline">Tagline</label>
                                    <input id="s-tagline" value="${escapeHtml(settings.tagline || "")}" maxlength="100">
                                </div>
                                <div class="form-group span-2">
                                    <label for="s-address">Address</label>
                                    <textarea id="s-address" placeholder="Shop address">${escapeHtml(settings.address || "")}</textarea>
                                </div>
                                <div class="form-group">
                                    <label for="s-phone">Phone</label>
                                    <input id="s-phone" type="tel" value="${escapeHtml(settings.phone || "")}" placeholder="Shop phone number">
                                </div>
                                <div class="form-group">
                                    <label for="s-email">Email</label>
                                    <input id="s-email" type="email" value="${escapeHtml(settings.email || "")}" placeholder="shop@example.com">
                                </div>
                                <div class="form-group">
                                    <label for="s-gstin">GSTIN</label>
                                    <input id="s-gstin" value="${escapeHtml(settings.gstin || "")}" placeholder="15-character GSTIN">
                                </div>
                                <div class="form-group">
                                    <label for="s-upi">UPI ID</label>
                                    <input id="s-upi" value="${escapeHtml(settings.upiId || "")}" placeholder="shop@upi">
                                </div>
                                <div class="form-group span-2">
                                    <label for="s-logo">Logo URL</label>
                                    <input id="s-logo" type="url" value="${escapeHtml(settings.logoUrl || "")}" placeholder="https://example.com/logo.png">
                                    <span class="input-hint">Optional. Use a public HTTPS image URL.</span>
                                </div>
                                <div class="form-group span-2">
                                    <span class="field-label">Logo preview</span>
                                    <div class="logo-preview" id="logo-preview">
                                        ${safeLogo ? `<img src="${escapeHtml(safeLogo)}" alt="Shop logo preview">` : escapeHtml((settings.shopName || "GE").split(/\s+/).map((part) => part[0]).join("").slice(0, 2).toUpperCase())}
                                    </div>
                                </div>
                            </div>
                        </div>

                        <div class="settings-section">
                            <h3>Invoice and quotation numbering</h3>
                            <p>The counter only moves forward when a document is saved atomically.</p>
                            <div class="form-grid">
                                <div class="form-group">
                                    <label for="s-invoice-prefix">Invoice prefix</label>
                                    <input id="s-invoice-prefix" value="${escapeHtml(settings.invoicePrefix || "GE")}" maxlength="12">
                                </div>
                                <div class="form-group">
                                    <label for="s-invoice-start">First invoice number</label>
                                    <input id="s-invoice-start" type="number" min="1" step="1" value="${escapeHtml(String(settings.invoiceStartNumber || 1))}">
                                </div>
                                <div class="form-group">
                                    <label for="s-quote-prefix">Quotation prefix</label>
                                    <input id="s-quote-prefix" value="${escapeHtml(settings.quotationPrefix || "QTN")}" maxlength="12">
                                </div>
                                <div class="form-group">
                                    <label for="s-gst-rate">Default GST rate (%)</label>
                                    <input id="s-gst-rate" type="number" min="0" max="50" step="0.01" value="${escapeHtml(String(settings.defaultGstRate ?? 18))}">
                                </div>
                                <div class="form-group">
                                    <label for="s-gst-type">Default GST treatment</label>
                                    <select id="s-gst-type">
                                        <option value="intra" ${settings.defaultTaxType !== "inter" ? "selected" : ""}>Intra-state (CGST + SGST)</option>
                                        <option value="inter" ${settings.defaultTaxType === "inter" ? "selected" : ""}>Inter-state (IGST)</option>
                                    </select>
                                </div>
                                <div class="form-group span-2">
                                    <div class="alert alert-info" style="margin:0;">
                                        <i class="fa-solid fa-circle-info"></i>
                                        <div>
                                            Next invoice: <strong>${escapeHtml(settings.invoicePrefix || "GE")}-${String(Number(settings.invoiceCounter || 0) + 1).padStart(4, "0")}</strong><br>
                                            Next quotation: <strong>${escapeHtml(settings.quotationPrefix || "QTN")}-${String(Number(settings.quotationCounter || 0) + 1).padStart(4, "0")}</strong>
                                        </div>
                                    </div>
                                </div>
                            </div>
                        </div>

                        <div class="settings-section">
                            <h3>Invoice footer and alerts</h3>
                            <p>Terms are printed at the bottom of customer documents.</p>
                            <div class="form-group">
                                <label for="s-terms">Invoice terms</label>
                                <textarea id="s-terms" maxlength="500">${escapeHtml(settings.invoiceTerms || "")}</textarea>
                            </div>
                            <label class="flex gap-8" style="align-items:center;margin-top:12px;">
                                <input type="checkbox" id="s-low-stock" ${settings.lowStockAlerts !== false ? "checked" : ""}>
                                Show low-stock alerts in the notification centre
                            </label>
                        </div>
                    </form>
                </section>

                <div class="grid">
                    <section class="card">
                        <div class="card-header">
                            <div><h2>Owner account</h2><p>Only this account can access shop data</p></div>
                            <span class="badge badge-success">Owner</span>
                        </div>
                        <div class="card-body">
                            <div class="detail-list">
                                <div><span>Name</span><strong>${escapeHtml(owner.name || "Shop Owner")}</strong></div>
                                <div><span>Sign-in email</span><strong>${escapeHtml(user.email || user.phoneNumber || "—")}</strong></div>
                                <div><span>Owner UID</span><strong style="font-size:10px;">${escapeHtml(owner.id)}</strong></div>
                                <div><span>Access</span><strong>Full owner access</strong></div>
                            </div>
                            <div class="divider"></div>
                            <p class="text-muted" style="font-size:11px;">
                                For security, passwords are managed by Firebase Authentication. Send a reset email to the signed-in address if you need to change it.
                            </p>
                            <button type="button" class="btn btn-secondary" id="send-password-reset">
                                <i class="fa-solid fa-key"></i> Send password reset email
                            </button>
                        </div>
                    </section>

                    <section class="card">
                        <div class="card-header">
                            <div><h2>Data safety</h2><p>Production data protection</p></div>
                        </div>
                        <div class="card-body">
                            <ul class="settings-note-list">
                                <li>Stock and sales are committed together in Firestore transactions.</li>
                                <li>Cancelled sales keep their audit record and restore stock safely.</li>
                                <li>Stock history is append-only and cannot be edited from the app.</li>
                                <li>Products and workers are archived instead of deleted.</li>
                            </ul>
                            <div class="alert alert-warning" style="margin-bottom:0;">
                                <i class="fa-solid fa-triangle-exclamation"></i>
                                <div>Changing invoice prefixes after using the system does not renumber old invoices. Existing records are never changed.</div>
                            </div>
                        </div>
                    </section>

                    <section class="card">
                        <div class="card-header">
                            <div><h2>Save changes</h2><p>All values are stored in Firestore</p></div>
                        </div>
                        <div class="card-body">
                            <button type="button" class="btn btn-primary w-100" id="save-settings-bottom">
                                <i class="fa-solid fa-floppy-disk"></i> Save settings
                            </button>
                        </div>
                    </section>
                </div>
            </div>
        `;

        bindPageEvents();
    }

    function bindPageEvents() {
        document.getElementById("save-settings-top")?.addEventListener("click", save);
        document.getElementById("save-settings")?.addEventListener("click", save);
        document.getElementById("save-settings-bottom")?.addEventListener("click", save);

        document.getElementById("s-logo")?.addEventListener("input", (event) => {
            const value = event.target.value.trim();
            const preview = document.getElementById("logo-preview");
            if (!preview) return;
            try {
                const url = new URL(value);
                if (!["http:", "https:"].includes(url.protocol)) throw new Error("Unsupported protocol");
                preview.innerHTML = `<img src="${escapeHtml(url.href)}" alt="Shop logo preview">`;
            } catch {
                preview.textContent = (document.getElementById("s-shop-name")?.value || "GE")
                    .split(/\s+/)
                    .map((part) => part[0])
                    .join("")
                    .slice(0, 2)
                    .toUpperCase();
            }
        });

        document.getElementById("send-password-reset")?.addEventListener("click", async (event) => {
            const email = getSession().user?.email;
            if (!email) {
                toast("This account does not have an email address for password reset.", "warning");
                return;
            }
            setBusy(event.currentTarget, true, "Sending…");
            try {
                await requestPasswordReset(email);
                toast(`Password reset email sent to ${email}.`);
            } catch (error) {
                toast(authErrorMessage(error), "error");
            } finally {
                setBusy(event.currentTarget, false);
            }
        });
    }

    async function save() {
        const form = document.getElementById("settings-form");
        if (!form?.reportValidity()) return;

        const phone = value("s-phone");
        const gstin = value("s-gstin");
        const email = value("s-email");
        const logoUrl = value("s-logo");

        if (phone && !isValidPhone(phone)) {
            toast("Enter a valid phone number.", "warning");
            document.getElementById("s-phone")?.focus();
            return;
        }
        if (!isValidGstin(gstin)) {
            toast("Enter a valid GSTIN or leave the field blank.", "warning");
            document.getElementById("s-gstin")?.focus();
            return;
        }
        if (email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
            toast("Enter a valid email address.", "warning");
            document.getElementById("s-email")?.focus();
            return;
        }
        if (logoUrl) {
            try {
                const url = new URL(logoUrl);
                if (!["http:", "https:"].includes(url.protocol)) throw new Error("Unsupported protocol");
            } catch {
                toast("Logo URL must start with http:// or https://.", "warning");
                document.getElementById("s-logo")?.focus();
                return;
            }
        }

        const buttons = ["save-settings-top", "save-settings", "save-settings-bottom"]
            .map((id) => document.getElementById(id))
            .filter(Boolean);
        buttons.forEach((button) => setBusy(button, true, "Saving…"));

        try {
            settings = await saveSettings({
                shopName: value("s-shop-name"),
                tagline: value("s-tagline"),
                address: value("s-address"),
                phone,
                email,
                gstin,
                upiId: value("s-upi"),
                logoUrl,
                invoicePrefix: value("s-invoice-prefix"),
                invoiceStartNumber: value("s-invoice-start"),
                quotationPrefix: value("s-quote-prefix"),
                defaultGstRate: value("s-gst-rate"),
                defaultTaxType: value("s-gst-type") || "intra",
                invoiceTerms: value("s-terms"),
                lowStockAlerts: document.getElementById("s-low-stock")?.checked ?? true
            });
            toast("Shop settings saved.");
            renderPage();
        } catch (error) {
            console.error(error);
            toast(firestoreErrorMessage(error), "error");
            buttons.forEach((button) => setBusy(button, false));
        }
    }

    function value(id) {
        return String(document.getElementById(id)?.value || "").trim();
    }
}
