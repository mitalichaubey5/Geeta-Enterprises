import assert from "node:assert/strict";
import fs from "node:fs";
import { fileURLToPath } from "node:url";
import {
    calculateInvoice,
    normaliseTaxType
} from "../../public/js/billing-calc.js";

const intra = calculateInvoice([
    { quantity: 2, rate: 100, discount: 10, gstRate: 18 }
]);
assert.equal(intra.subtotal, 200);
assert.equal(intra.itemDiscountTotal, 10);
assert.equal(intra.taxableAmount, 190);
assert.equal(intra.gstTotal, 34.2);
assert.equal(intra.cgstAmount, 17.1);
assert.equal(intra.sgstAmount, 17.1);
assert.equal(intra.igstAmount, 0);
assert.equal(intra.grandTotal, 224.2);

const inter = calculateInvoice([
    { quantity: 2, rate: 100, discount: 10, gstRate: 18 }
], { taxType: "inter" });
assert.equal(inter.igstAmount, 34.2);
assert.equal(inter.cgstAmount, 0);
assert.equal(inter.sgstAmount, 0);

const discounted = calculateInvoice([
    { quantity: 1, rate: 100, discount: 0, gstRate: 18 },
    { quantity: 1, rate: 200, discount: 20, gstRate: 12 }
], { invoiceDiscount: 28 });
assert.equal(discounted.invoiceDiscount, 28);
assert.equal(discounted.discountTotal, 48);
assert.equal(discounted.taxableAmount, 252);
assert.equal(discounted.gstTotal, 35.64);
assert.equal(discounted.grandTotal, 287.64);
assert.equal(discounted.lines[0].invoiceDiscountShare, 10);
assert.equal(discounted.lines[1].invoiceDiscountShare, 18);

const clamped = calculateInvoice([
    { quantity: 1, rate: 100, discount: 0, gstRate: 18 }
], { invoiceDiscount: 500 });
assert.equal(clamped.invoiceDiscount, 100);
assert.equal(clamped.taxableAmount, 0);

const split = calculateInvoice([
    { quantity: 1, rate: 100.05, discount: 0, gstRate: 18 }
]);
assert.equal(split.gstTotal, 18.01);
assert.equal(split.cgstAmount, 9.01);
assert.equal(split.sgstAmount, 9);
assert.equal(Number((split.cgstAmount + split.sgstAmount).toFixed(2)), split.gstTotal);

assert.equal(normaliseTaxType("", "inter"), "inter");
assert.equal(normaliseTaxType("nonsense", "inter"), "intra");

const reportSource = fs.readFileSync(
    fileURLToPath(new URL("../../public/js/reports.js", import.meta.url)),
    "utf8"
);
assert.ok(
    reportSource.includes("toDate as parseDateValue"),
    "reports.js must alias the imported date parser so the range variable cannot shadow it"
);
assert.ok(
    reportSource.includes("const date = parseDateValue(value)"),
    "reports.js date helpers must call the aliased parser"
);

console.log("Frontend billing calculations and reports regression checks passed.");
