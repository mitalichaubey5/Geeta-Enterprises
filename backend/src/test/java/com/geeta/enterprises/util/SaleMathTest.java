package com.geeta.enterprises.util;

import com.geeta.enterprises.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SaleMathTest {

    @Test
    void intraStateInvoiceSplitsGstIntoEqualHalves() {
        SaleMath.Calculation calculation = SaleMath.calculate(
                List.of(line(200, 10, 18)),
                0,
                SaleMath.INTRA_STATE
        );

        Map<String, Object> totals = calculation.totals();
        assertEquals(200.0, totals.get("subtotal"));
        assertEquals(10.0, totals.get("itemDiscountTotal"));
        assertEquals(190.0, totals.get("taxableAmount"));
        assertEquals(34.20, totals.get("gstTotal"));
        assertEquals(17.10, totals.get("cgstAmount"));
        assertEquals(17.10, totals.get("sgstAmount"));
        assertEquals(0.0, totals.get("igstAmount"));
        assertEquals(224.20, totals.get("grandTotal"));
        assertEquals("intra", totals.get("taxType"));
    }

    @Test
    void interStateInvoiceUsesIgstOnly() {
        SaleMath.Calculation calculation = SaleMath.calculate(
                List.of(line(200, 10, 18)),
                0,
                SaleMath.INTER_STATE
        );

        Map<String, Object> totals = calculation.totals();
        assertEquals(34.20, totals.get("gstTotal"));
        assertEquals(0.0, totals.get("cgstAmount"));
        assertEquals(0.0, totals.get("sgstAmount"));
        assertEquals(34.20, totals.get("igstAmount"));
        assertEquals("inter", totals.get("taxType"));
    }

    @Test
    void invoiceDiscountIsAllocatedAcrossLinesBeforeGst() {
        SaleMath.Calculation calculation = SaleMath.calculate(
                List.of(line(100, 0, 18), line(200, 20, 12)),
                28,
                SaleMath.INTRA_STATE
        );

        Map<String, Object> totals = calculation.totals();
        assertEquals(300.0, totals.get("subtotal"));
        assertEquals(20.0, totals.get("itemDiscountTotal"));
        assertEquals(28.0, totals.get("invoiceDiscount"));
        assertEquals(48.0, totals.get("discountTotal"));
        assertEquals(252.0, totals.get("taxableAmount"));
        assertEquals(35.64, totals.get("gstTotal"));
        assertEquals(287.64, totals.get("grandTotal"));

        assertEquals(10.0, calculation.lines().get(0).get("invoiceDiscountShare"));
        assertEquals(18.0, calculation.lines().get(1).get("invoiceDiscountShare"));
        assertEquals(90.0, calculation.lines().get(0).get("taxable"));
        assertEquals(162.0, calculation.lines().get(1).get("taxable"));
    }

    @Test
    void gstSplitAlwaysAddsBackToTheRoundedGstTotal() {
        SaleMath.Calculation calculation = SaleMath.calculate(
                List.of(line(100.05, 0, 18)),
                0,
                SaleMath.INTRA_STATE
        );

        Map<String, Object> totals = calculation.totals();
        assertEquals(18.01, totals.get("gstTotal"));
        assertEquals(9.01, totals.get("cgstAmount"));
        assertEquals(9.00, totals.get("sgstAmount"));
        assertEquals(
                (double) totals.get("gstTotal"),
                (double) totals.get("cgstAmount") + (double) totals.get("sgstAmount"),
                0.0001
        );
    }

    @Test
    void invoiceDiscountCannotExceedTaxableAmount() {
        assertThrows(BadRequestException.class, () -> SaleMath.calculate(
                List.of(line(100, 0, 18)),
                100.01,
                SaleMath.INTRA_STATE
        ));
    }

    @Test
    void taxTypeFallsBackToConfiguredDefaultAndRejectsInvalidValues() {
        assertEquals("inter", SaleMath.normaliseTaxType("", "inter"));
        assertEquals("intra", SaleMath.normaliseTaxType(null, null));
        assertThrows(BadRequestException.class, () -> SaleMath.normaliseTaxType("union", "intra"));
    }

    private Map<String, Object> line(double gross, double discount, double gstRate) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("gross", gross);
        line.put("discount", discount);
        line.put("gstRate", gstRate);
        return line;
    }
}
