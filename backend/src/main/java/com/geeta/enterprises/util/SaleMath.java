package com.geeta.enterprises.util;

import com.geeta.enterprises.exception.BadRequestException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Server-side invoice arithmetic. The browser may suggest prices and discounts,
 * but these calculations are authoritative and are written to Firestore.
 */
public final class SaleMath {

    public static final String INTRA_STATE = "intra";
    public static final String INTER_STATE = "inter";

    private SaleMath() {
    }

    public static String normaliseTaxType(String value, String fallback) {
        String candidate = Text.clean(value, 20).toLowerCase(Locale.ROOT);
        if (candidate.isBlank()) {
            candidate = Text.clean(fallback, 20).toLowerCase(Locale.ROOT);
        }
        if (candidate.isBlank()) {
            return INTRA_STATE;
        }
        if (!INTRA_STATE.equals(candidate) && !INTER_STATE.equals(candidate)) {
            throw new BadRequestException("Choose a valid GST treatment.");
        }
        return candidate;
    }

    /**
     * Applies the invoice-level discount proportionally across the taxable value
     * of each line, then recalculates GST on the reduced taxable value. This
     * keeps the tax treatment correct when lines carry different GST rates.
     */
    public static Calculation calculate(List<Map<String, Object>> sourceLines, double requestedInvoiceDiscount, String taxType) {
        String resolvedTaxType = normaliseTaxType(taxType, INTRA_STATE);
        List<Map<String, Object>> lines = new ArrayList<>();
        double subtotal = 0;
        double itemDiscountTotal = 0;
        double taxableBeforeInvoiceDiscount = 0;

        for (Map<String, Object> source : sourceLines) {
            Map<String, Object> line = new LinkedHashMap<>(source);
            double gross = Numbers.round2(Maps.number(line, "gross"));
            double discount = Numbers.round2(Maps.number(line, "discount"));
            double taxable = Numbers.round2(gross - discount);
            line.put("gross", gross);
            line.put("discount", discount);
            line.put("taxableBeforeInvoiceDiscount", taxable);
            lines.add(line);
            subtotal += gross;
            itemDiscountTotal += discount;
            taxableBeforeInvoiceDiscount += taxable;
        }

        subtotal = Numbers.round2(subtotal);
        itemDiscountTotal = Numbers.round2(itemDiscountTotal);
        taxableBeforeInvoiceDiscount = Numbers.round2(taxableBeforeInvoiceDiscount);
        double invoiceDiscount = Numbers.round2(Math.max(0, requestedInvoiceDiscount));
        if (invoiceDiscount > taxableBeforeInvoiceDiscount) {
            throw new BadRequestException("Invoice discount cannot exceed the taxable amount.");
        }

        double remaining = invoiceDiscount;
        for (int index = 0; index < lines.size(); index++) {
            Map<String, Object> line = lines.get(index);
            double lineTaxable = Numbers.round2(Maps.number(line, "taxableBeforeInvoiceDiscount"));
            double share;
            if (index == lines.size() - 1) {
                share = remaining;
            } else if (taxableBeforeInvoiceDiscount <= 0) {
                share = 0;
            } else {
                share = Numbers.round2(invoiceDiscount * lineTaxable / taxableBeforeInvoiceDiscount);
                share = Math.min(share, remaining);
            }
            share = Numbers.round2(Math.max(0, Math.min(share, lineTaxable)));
            remaining = Numbers.round2(Math.max(0, remaining - share));

            double taxable = Numbers.round2(lineTaxable - share);
            double gstRate = Numbers.round2(Maps.number(line, "gstRate"));
            double gstAmount = Numbers.round2(taxable * gstRate / 100);
            line.put("invoiceDiscountShare", share);
            line.put("taxable", taxable);
            line.put("gstAmount", gstAmount);
            line.put("total", Numbers.round2(taxable + gstAmount));
        }

        // If rounding left a paisa unallocated, add it to the last taxable line.
        if (remaining > 0 && !lines.isEmpty()) {
            Map<String, Object> last = lines.get(lines.size() - 1);
            double previousShare = Maps.number(last, "invoiceDiscountShare");
            double lineTaxable = Maps.number(last, "taxableBeforeInvoiceDiscount");
            double adjustedShare = Numbers.round2(Math.min(lineTaxable, previousShare + remaining));
            double taxable = Numbers.round2(lineTaxable - adjustedShare);
            double gstRate = Numbers.round2(Maps.number(last, "gstRate"));
            double gstAmount = Numbers.round2(taxable * gstRate / 100);
            last.put("invoiceDiscountShare", adjustedShare);
            last.put("taxable", taxable);
            last.put("gstAmount", gstAmount);
            last.put("total", Numbers.round2(taxable + gstAmount));
            invoiceDiscount = Numbers.round2(invoiceDiscount + (adjustedShare - previousShare));
        }

        double taxableAmount = 0;
        double gstTotal = 0;
        for (Map<String, Object> line : lines) {
            taxableAmount += Maps.number(line, "taxable");
            gstTotal += Maps.number(line, "gstAmount");
        }
        taxableAmount = Numbers.round2(taxableAmount);
        gstTotal = Numbers.round2(gstTotal);

        double cgstAmount = 0;
        double sgstAmount = 0;
        double igstAmount = 0;
        if (INTER_STATE.equals(resolvedTaxType)) {
            igstAmount = gstTotal;
        } else {
            cgstAmount = Numbers.round2(gstTotal / 2);
            sgstAmount = Numbers.round2(gstTotal - cgstAmount);
        }

        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("subtotal", subtotal);
        totals.put("itemDiscountTotal", itemDiscountTotal);
        totals.put("invoiceDiscount", invoiceDiscount);
        totals.put("discountTotal", Numbers.round2(itemDiscountTotal + invoiceDiscount));
        totals.put("taxableAmount", taxableAmount);
        totals.put("gstTotal", gstTotal);
        totals.put("cgstAmount", cgstAmount);
        totals.put("sgstAmount", sgstAmount);
        totals.put("igstAmount", igstAmount);
        totals.put("grandTotal", Numbers.round2(taxableAmount + gstTotal));
        totals.put("taxType", resolvedTaxType);
        return new Calculation(List.copyOf(lines), totals);
    }

    public record Calculation(List<Map<String, Object>> lines, Map<String, Object> totals) {
    }
}
