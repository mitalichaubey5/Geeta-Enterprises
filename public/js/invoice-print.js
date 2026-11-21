// ============================================================
// Printable invoice / quotation document
// ============================================================

import { escapeHtml, money, formatDate, toDate } from "./ui.js";

function safeHttpUrl(value) {
    try {
        const url = new URL(value);
        return ["http:", "https:"].includes(url.protocol) ? url.href : "";
    } catch {
        return "";
    }
}

function invoiceDocument(sale, settings, title = "Tax Invoice", documentType = "invoice") {
    const shopName = settings.shopName || "Geeta Enterprises";
    const logo = safeHttpUrl(settings.logoUrl || "");
    const customer = sale.customer || {};
    const items = sale.items || [];
    const isQuotation = documentType === "quotation";
    const isCancelled = sale.status === "cancelled";
    const paymentStatus = isCancelled ? "Cancelled" : (sale.paymentStatus || "pending");
    const balanceDue = Number(sale.balanceDue) || 0;
    const itemDiscount = Number(sale.itemDiscountTotal ?? sale.discountTotal) || 0;
    const invoiceDiscount = Number(sale.invoiceDiscount) || 0;
    const taxType = sale.taxType === "inter" ? "inter" : "intra";

    return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>${escapeHtml(title)} ${escapeHtml(sale.invoiceNumber || "")} | ${escapeHtml(shopName)}</title>
<style>
    * { box-sizing: border-box; }
    body { margin: 0; padding: 28px; color: #102a33; background: #eef3f4; font-family: "Segoe UI", Arial, sans-serif; font-size: 12px; }
    .sheet { width: 210mm; min-height: 280mm; margin: 0 auto; padding: 16mm 14mm; background: #fff; box-shadow: 0 18px 50px rgba(16,42,51,.12); }
    .top { display: flex; justify-content: space-between; gap: 24px; padding-bottom: 18px; border-bottom: 2px solid #0f766e; }
    .brand { display: flex; align-items: center; gap: 12px; }
    .logo { display: grid; width: 54px; height: 54px; place-items: center; border-radius: 12px; color: #fff; background: #0f766e; font-size: 18px; font-weight: 800; overflow: hidden; }
    .logo img { width: 100%; height: 100%; object-fit: contain; }
    .brand h1 { margin: 0; font-size: 20px; letter-spacing: -.03em; }
    .brand p { margin: 3px 0 0; color: #667d85; font-size: 10px; }
    .invoice-title { text-align: right; }
    .invoice-title span { display: inline-block; padding: 5px 9px; border-radius: 99px; color: #0f766e; background: #e0f2ef; font-size: 9px; font-weight: 700; text-transform: uppercase; letter-spacing: .08em; }
    .invoice-title h2 { margin: 7px 0 2px; font-size: 22px; letter-spacing: -.03em; }
    .invoice-title p { margin: 0; color: #667d85; font-size: 10px; }
    .meta { display: grid; grid-template-columns: 1fr 1fr; gap: 18px; padding: 18px 0; }
    .label { color: #7a9097; font-size: 9px; font-weight: 700; letter-spacing: .07em; text-transform: uppercase; }
    .value { margin-top: 3px; color: #102a33; font-size: 12px; font-weight: 600; line-height: 1.6; }
    .muted { color: #667d85; font-weight: 400; }
    table { width: 100%; border-collapse: collapse; margin-top: 4px; }
    th { padding: 8px 7px; border-bottom: 1px solid #dce6ea; color: #667d85; background: #f6fafb; font-size: 8px; font-weight: 700; text-align: left; text-transform: uppercase; letter-spacing: .05em; }
    td { padding: 9px 7px; border-bottom: 1px solid #edf3f4; vertical-align: top; }
    td.right, th.right { text-align: right; }
    .item-name { font-weight: 600; }
    .item-sub { color: #7a9097; font-size: 9px; }
    .totals { display: flex; justify-content: flex-end; margin-top: 14px; }
    .totals-box { width: 290px; }
    .total-row { display: flex; justify-content: space-between; gap: 20px; padding: 5px 0; color: #5e7680; }
    .total-row strong { color: #102a33; font-weight: 600; }
    .total-row.grand { margin-top: 5px; padding-top: 9px; border-top: 2px solid #0f766e; color: #102a33; font-size: 15px; font-weight: 700; }
    .total-row.grand strong { font-size: 18px; color: #0f766e; }
    .payment { display: flex; flex-wrap: wrap; gap: 10px 24px; margin-top: 18px; padding: 12px 14px; border-radius: 10px; background: #f6fafb; }
    .payment span { color: #7a9097; font-size: 9px; text-transform: uppercase; letter-spacing: .05em; }
    .payment strong { display: block; color: #102a33; font-size: 12px; }
    .status { display: inline-block; padding: 3px 7px; border-radius: 99px; color: ${paymentStatus === "paid" ? "#047857" : paymentStatus === "pending" ? "#b45309" : "#c2413a"}; background: ${paymentStatus === "paid" ? "#e7f7ef" : paymentStatus === "pending" ? "#fff4df" : "#fdecea"}; font-size: 9px; font-weight: 700; }
    .notes { margin-top: 18px; padding-top: 13px; border-top: 1px solid #dce6ea; color: #667d85; font-size: 9px; line-height: 1.7; }
    .footer { margin-top: 30px; display: flex; justify-content: space-between; gap: 20px; color: #7a9097; font-size: 9px; }
    .signature { width: 190px; padding-top: 38px; border-top: 1px solid #dce6ea; text-align: center; color: #5e7680; }
    .cancelled { margin: 14px 0; padding: 10px 12px; border: 1px solid #f5c6c2; border-radius: 8px; color: #8f2d28; background: #fdecea; font-weight: 600; }
    @media print {
        body { padding: 0; background: #fff; }
        .sheet { width: auto; min-height: 0; margin: 0; padding: 10mm; box-shadow: none; }
    }
</style>
</head>
<body>
    <main class="sheet">
        <div class="top">
            <div class="brand">
                <div class="logo">${logo ? `<img src="${escapeHtml(logo)}" alt="">` : escapeHtml((shopName || "GE").split(/\s+/).map((part) => part[0]).join("").slice(0, 2).toUpperCase())}</div>
                <div>
                    <h1>${escapeHtml(shopName)}</h1>
                    <p>${escapeHtml(settings.tagline || "Glass • Aluminium • Hardware")}</p>
                </div>
            </div>
            <div class="invoice-title">
                <span>${escapeHtml(title)}</span>
                <h2>${escapeHtml(sale.invoiceNumber || sale.quotationNumber || "—")}</h2>
                <p>${formatDate(sale.billDate || sale.createdAt)}</p>
            </div>
        </div>

        ${isCancelled ? `<div class="cancelled">This document was cancelled${sale.cancellationReason ? `: ${escapeHtml(sale.cancellationReason)}` : "."} Stock was restored.</div>` : ""}

        <div class="meta">
            <div>
                <div class="label">${isQuotation ? "Prepared for" : "Billed to"}</div>
                <div class="value">${escapeHtml(customer.name || "Walk-in customer")}</div>
                <div class="value muted">
                    ${customer.phone ? `${escapeHtml(customer.phone)}<br>` : ""}
                    ${customer.gstin ? `GSTIN: ${escapeHtml(customer.gstin)}<br>` : ""}
                    ${customer.address ? escapeHtml(customer.address) : ""}
                </div>
            </div>
            <div style="text-align:right;">
                <div class="label">From</div>
                <div class="value">${escapeHtml(shopName)}</div>
                <div class="value muted">
                    ${settings.address ? `${escapeHtml(settings.address)}<br>` : ""}
                    ${settings.phone ? `${escapeHtml(settings.phone)}<br>` : ""}
                    ${settings.gstin ? `GSTIN: ${escapeHtml(settings.gstin)}` : ""}
                </div>
            </div>
        </div>

        <table>
            <thead>
                <tr>
                    <th style="width:5%;">#</th>
                    <th style="width:35%;">Item</th>
                    <th class="right">Qty</th>
                    <th class="right">Rate</th>
                    <th class="right">Discount</th>
                    <th class="right">GST</th>
                    <th class="right">Amount</th>
                </tr>
            </thead>
            <tbody>
                ${items.length ? items.map((item, index) => `
                    <tr>
                        <td>${index + 1}</td>
                        <td>
                            <div class="item-name">${escapeHtml(item.productName || item.name || "Item")}</div>
                            <div class="item-sub">${escapeHtml(item.productCode || "")}${item.hsnCode ? ` • HSN ${escapeHtml(item.hsnCode)}` : ""} • ${escapeHtml(item.unit || "")}</div>
                        </td>
                        <td class="right">${escapeHtml(String(item.quantity))}</td>
                        <td class="right">${money(item.rate ?? item.price)}</td>
                        <td class="right">${money(item.discount)}</td>
                        <td class="right">${escapeHtml(String(item.gstRate ?? item.gst ?? 0))}%</td>
                        <td class="right">${money(item.total ?? ((Number(item.quantity) * Number(item.rate ?? item.price)) - Number(item.discount || 0)))}</td>
                    </tr>
                `).join("") : `<tr><td colspan="7" style="text-align:center;color:#7a9097;padding:24px;">No items</td></tr>`}
            </tbody>
        </table>

        <div class="totals">
            <div class="totals-box">
                <div class="total-row"><span>Subtotal</span><strong>${money(sale.subtotal)}</strong></div>
                <div class="total-row"><span>Item discount</span><strong>− ${money(itemDiscount)}</strong></div>
                ${invoiceDiscount > 0 ? `<div class="total-row"><span>Invoice discount</span><strong>− ${money(invoiceDiscount)}</strong></div>` : ""}
                <div class="total-row"><span>Taxable amount</span><strong>${money(sale.taxableAmount)}</strong></div>
                ${taxType === "inter"
                    ? `<div class="total-row"><span>IGST</span><strong>${money(sale.igstAmount)}</strong></div>`
                    : `<div class="total-row"><span>CGST</span><strong>${money(sale.cgstAmount)}</strong></div>
                       <div class="total-row"><span>SGST</span><strong>${money(sale.sgstAmount)}</strong></div>`}
                <div class="total-row grand"><span>${isQuotation ? "Quotation total" : "Grand total"}</span><strong>${money(sale.grandTotal)}</strong></div>
            </div>
        </div>

        ${isQuotation ? `
            <div class="payment">
                <div><span>Quotation status</span><strong><span class="status">${escapeHtml(sale.status || "draft")}</span></strong></div>
                <div><span>Valid until</span><strong>${sale.validUntil ? formatDate(sale.validUntil) : "Not specified"}</strong></div>
                <div><span>Payment</span><strong>Not collected</strong></div>
                ${settings.upiId ? `<div><span>UPI ID</span><strong>${escapeHtml(settings.upiId)}</strong></div>` : ""}
            </div>
        ` : `
            <div class="payment">
                <div><span>Payment status</span><strong><span class="status">${escapeHtml(paymentStatus)}</span></strong></div>
                <div><span>Payment method</span><strong>${escapeHtml(sale.paymentMethod || "—")}</strong></div>
                <div><span>Amount received</span><strong>${money(sale.amountReceived)}</strong></div>
                <div><span>${balanceDue > 0 ? "Balance due" : "Change returned"}</span><strong>${money(balanceDue > 0 ? balanceDue : sale.changeDue)}</strong></div>
                ${settings.upiId ? `<div><span>UPI ID</span><strong>${escapeHtml(settings.upiId)}</strong></div>` : ""}
            </div>
        `}

        ${sale.notes ? `<div class="notes"><strong>Notes:</strong> ${escapeHtml(sale.notes)}</div>` : ""}
        <div class="notes">${escapeHtml(isQuotation ? "This quotation is an estimate and not a tax invoice. Prices are valid until the date shown above." : (settings.invoiceTerms || "Thank you for your business."))}</div>

        <div class="footer">
            <div>Generated by Geeta Enterprises ERP</div>
            <div class="signature">Authorised signatory</div>
        </div>
    </main>
</body>
</html>`;
}

export function printInvoice(sale, settings, title = "Tax Invoice", documentType = "invoice") {
    const printWindow = window.open("", "_blank", "width=980,height=780");
    if (!printWindow) {
        throw new Error("The print window was blocked. Allow pop-ups for this site and try again.");
    }
    printWindow.document.open();
    printWindow.document.write(invoiceDocument(sale, settings, title, documentType));
    printWindow.document.close();
    printWindow.focus();
    window.setTimeout(() => {
        try {
            printWindow.print();
        } catch {
            // The user can still use the browser's print command.
        }
    }, 350);
}

export function whatsappInvoiceLink(sale, settings) {
    const phone = String(sale.customer?.phone || "").replace(/\D/g, "");
    const lines = [
        `*${settings.shopName || "Geeta Enterprises"}*`,
        `Invoice: ${sale.invoiceNumber || "—"}`,
        `Date: ${formatDate(sale.billDate || sale.createdAt)}`,
        `Customer: ${sale.customer?.name || "Customer"}`,
        `Amount: ${money(sale.grandTotal)}`,
        `Paid: ${money(sale.amountReceived)}`,
        `Balance: ${money(sale.balanceDue)}`,
        "",
        "Thank you for your business."
    ];
    const text = encodeURIComponent(lines.join("\n"));
    return phone ? `https://wa.me/${phone.length === 10 ? `91${phone}` : phone}?text=${text}` : `https://wa.me/?text=${text}`;
}

export function whatsappQuotationLink(quote, settings) {
    const phone = String(quote.customer?.phone || "").replace(/\D/g, "");
    const lines = [
        `*${settings.shopName || "Geeta Enterprises"}*`,
        `Quotation: ${quote.quotationNumber || "—"}`,
        `Date: ${formatDate(quote.createdAt)}`,
        quote.validUntil ? `Valid until: ${formatDate(quote.validUntil)}` : "",
        `Customer: ${quote.customer?.name || "Customer"}`,
        `Estimated total: ${money(quote.grandTotal)}`,
        "",
        "This is a quotation, not a tax invoice. Please contact us to confirm the order."
    ].filter(Boolean);
    const text = encodeURIComponent(lines.join("\n"));
    return phone ? `https://wa.me/${phone.length === 10 ? `91${phone}` : phone}?text=${text}` : `https://wa.me/?text=${text}`;
}

export function invoiceDateLabel(value) {
    return formatDate(toDate(value));
}
