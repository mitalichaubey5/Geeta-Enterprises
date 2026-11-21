// ============================================================
// Invoice arithmetic shared by the billing screen and its tests.
// The backend recalculates every value; this module keeps the
// on-screen preview consistent with the authoritative totals.
// ============================================================

export const INTRA_STATE = "intra";
export const INTER_STATE = "inter";

function round2(value) {
    const number = Number(value);
    if (!Number.isFinite(number)) return 0;
    return Math.round((number + Number.EPSILON) * 100) / 100;
}

export function normaliseTaxType(value, fallback = INTRA_STATE) {
    const candidate = String(value || "").trim().toLowerCase();
    const resolved = candidate || String(fallback || "").trim().toLowerCase() || INTRA_STATE;
    return resolved === INTER_STATE ? INTER_STATE : INTRA_STATE;
}

/**
 * Calculates item discounts, allocates an invoice-level discount across the
 * taxable value of each line, and applies GST at line level. An inter-state
 * invoice produces IGST; an intra-state invoice produces CGST + SGST.
 */
export function calculateInvoice(items, {
    invoiceDiscount = 0,
    taxType = INTRA_STATE,
    amountReceived = 0
} = {}) {
    const resolvedTaxType = normaliseTaxType(taxType);
    const source = Array.isArray(items) ? items : [];
    let subtotal = 0;
    let itemDiscountTotal = 0;
    let taxableBeforeInvoiceDiscount = 0;

    const lines = source.map((item) => {
        const quantity = Math.max(0, round2(item.quantity));
        const rate = Math.max(0, round2(item.rate));
        const gross = round2(quantity * rate);
        const discount = Math.min(gross, Math.max(0, round2(item.discount)));
        const taxable = round2(gross - discount);
        subtotal += gross;
        itemDiscountTotal += discount;
        taxableBeforeInvoiceDiscount += taxable;
        return {
            ...item,
            quantity,
            rate,
            gross,
            discount,
            taxableBeforeInvoiceDiscount: taxable,
            gstRate: Math.min(50, Math.max(0, round2(item.gstRate)))
        };
    });

    subtotal = round2(subtotal);
    itemDiscountTotal = round2(itemDiscountTotal);
    taxableBeforeInvoiceDiscount = round2(taxableBeforeInvoiceDiscount);
    const requestedInvoiceDiscount = Math.max(0, round2(invoiceDiscount));
    const appliedInvoiceDiscount = Math.min(requestedInvoiceDiscount, taxableBeforeInvoiceDiscount);

    let remaining = appliedInvoiceDiscount;
    lines.forEach((line, index) => {
        let share;
        if (index === lines.length - 1) {
            share = remaining;
        } else if (taxableBeforeInvoiceDiscount <= 0) {
            share = 0;
        } else {
            share = round2(appliedInvoiceDiscount * line.taxableBeforeInvoiceDiscount / taxableBeforeInvoiceDiscount);
            share = Math.min(share, remaining);
        }
        share = round2(Math.max(0, Math.min(share, line.taxableBeforeInvoiceDiscount)));
        remaining = round2(Math.max(0, remaining - share));

        const taxable = round2(line.taxableBeforeInvoiceDiscount - share);
        const gstAmount = round2(taxable * line.gstRate / 100);
        line.invoiceDiscountShare = share;
        line.taxable = taxable;
        line.gstAmount = gstAmount;
        line.total = round2(taxable + gstAmount);
    });

    if (remaining > 0 && lines.length) {
        const last = lines[lines.length - 1];
        const adjustedShare = round2(Math.min(last.taxableBeforeInvoiceDiscount, last.invoiceDiscountShare + remaining));
        const taxable = round2(last.taxableBeforeInvoiceDiscount - adjustedShare);
        const gstAmount = round2(taxable * last.gstRate / 100);
        last.invoiceDiscountShare = adjustedShare;
        last.taxable = taxable;
        last.gstAmount = gstAmount;
        last.total = round2(taxable + gstAmount);
    }

    const taxableAmount = round2(lines.reduce((sum, line) => sum + line.taxable, 0));
    const gstTotal = round2(lines.reduce((sum, line) => sum + line.gstAmount, 0));
    const cgstAmount = resolvedTaxType === INTER_STATE ? 0 : round2(gstTotal / 2);
    const sgstAmount = resolvedTaxType === INTER_STATE ? 0 : round2(gstTotal - cgstAmount);
    const igstAmount = resolvedTaxType === INTER_STATE ? gstTotal : 0;
    const grandTotal = round2(taxableAmount + gstTotal);
    const received = Math.max(0, round2(amountReceived));
    const balanceDue = Math.max(0, round2(grandTotal - received));
    const changeDue = Math.max(0, round2(received - grandTotal));
    const paymentStatus = balanceDue <= 0 ? "paid" : received > 0 ? "partial" : "pending";

    return {
        lines,
        taxType: resolvedTaxType,
        subtotal,
        itemDiscountTotal,
        invoiceDiscount: round2(appliedInvoiceDiscount),
        requestedInvoiceDiscount,
        discountTotal: round2(itemDiscountTotal + appliedInvoiceDiscount),
        taxableAmount,
        gstTotal,
        cgstAmount,
        sgstAmount,
        igstAmount,
        grandTotal,
        amountReceived: received,
        balanceDue,
        changeDue,
        paymentStatus
    };
}
