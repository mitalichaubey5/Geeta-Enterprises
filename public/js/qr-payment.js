// ============================================================
// UPI payment QR page
// ============================================================

import { requireOwner } from "./auth.js";
import { renderShell, pageHeader } from "./layout.js";
import { getSettings, firestoreErrorMessage } from "./data.js";
import {
    escapeHtml,
    money,
    pageParam,
    emptyState,
    loadingState,
    toast
} from "./ui.js";

const session = await requireOwner();
if (session) {
    const content = renderShell({
        active: "billing",
        title: "UPI Payment",
        subtitle: "Scan the shop UPI QR to collect a payment.",
        actions: `<a class="btn btn-secondary" href="billing.html"><i class="fa-solid fa-arrow-left"></i> Back to billing</a>`
    });

    content.innerHTML = loadingState("Preparing payment QR…");
    initialise();

    async function initialise() {
        try {
            const settings = await getSettings();
            const upiId = String(settings.upiId || "").trim();
            const amount = Math.max(0, Number(pageParam("amount")) || 0);

            if (!upiId) {
                content.innerHTML = `
                    ${pageHeader({
                        eyebrow: "Payments",
                        title: "UPI payment QR",
                        description: "Add the shop UPI ID in settings to generate a payment QR."
                    })}
                    ${emptyState(
                        "fa-qrcode",
                        "UPI ID is not configured",
                        "Open Settings and add the shop UPI ID. No payment details are invented by the app.",
                        `<a class="btn btn-primary" href="admin-settings.html"><i class="fa-solid fa-gear"></i> Open settings</a>`
                    )}
                `;
                return;
            }

            const payeeName = settings.shopName || "Geeta Enterprises";
            const upiUri = `upi://pay?pa=${encodeURIComponent(upiId)}&pn=${encodeURIComponent(payeeName)}&cu=INR${amount > 0 ? `&am=${amount.toFixed(2)}` : ""}`;
            const qrUrl = `https://api.qrserver.com/v1/create-qr-code/?size=280x280&data=${encodeURIComponent(upiUri)}`;

            content.innerHTML = `
                ${pageHeader({
                    eyebrow: "Payments",
                    title: "UPI payment QR",
                    description: "The QR is generated from the UPI ID saved in shop settings.",
                    actions: `<a class="btn btn-secondary" href="billing.html"><i class="fa-solid fa-arrow-left"></i> Back to billing</a>`
                })}

                <section class="card" style="max-width:560px;margin:0 auto;">
                    <div class="card-body" style="text-align:center;">
                        <div class="brand-mark" style="margin:0 auto 12px;">GE</div>
                        <h2 style="margin-bottom:4px;">${escapeHtml(payeeName)}</h2>
                        <p class="text-muted" style="font-size:11px;">Scan with any UPI app</p>

                        <div style="display:inline-flex;padding:16px;margin:16px auto;border:1px solid var(--border);border-radius:18px;background:#fff;">
                            <img src="${escapeHtml(qrUrl)}" width="260" height="260" alt="UPI payment QR for ${escapeHtml(payeeName)}" style="display:block;">
                        </div>

                        ${amount > 0 ? `<p style="font-size:22px;font-weight:700;margin:0 0 8px;">${money(amount)}</p>` : ""}
                        <p class="text-muted" style="font-size:11px;margin-bottom:4px;">UPI ID</p>
                        <p style="font-size:14px;font-weight:600;overflow-wrap:anywhere;margin-bottom:16px;">${escapeHtml(upiId)}</p>

                        <div class="toolbar-group" style="justify-content:center;">
                            <button type="button" class="btn btn-secondary" id="copy-upi"><i class="fa-solid fa-copy"></i> Copy UPI ID</button>
                            <a class="btn btn-primary" href="${escapeHtml(upiUri)}"><i class="fa-solid fa-mobile-screen-button"></i> Open UPI app</a>
                        </div>

                        <p class="input-hint mt-16">Payment confirmation must be checked in the UPI app. Creating a bill does not confirm a payment automatically.</p>
                    </div>
                </section>
            `;

            document.getElementById("copy-upi")?.addEventListener("click", async () => {
                try {
                    await navigator.clipboard.writeText(upiId);
                    toast("UPI ID copied.");
                } catch {
                    toast("Could not copy automatically. Select the UPI ID and copy it manually.", "warning");
                }
            });
        } catch (error) {
            console.error(error);
            content.innerHTML = `
                <div class="alert alert-error" role="alert">
                    <i class="fa-solid fa-circle-exclamation"></i>
                    <div><strong>Payment page could not load.</strong><br>${escapeHtml(firestoreErrorMessage(error))}</div>
                </div>
            `;
        }
    }
}
