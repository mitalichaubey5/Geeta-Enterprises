package com.geeta.enterprises.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SettingsRequest(
        @Size(max = 120, message = "Shop name must be 120 characters or fewer")
        String shopName,
        @Size(max = 150, message = "Tagline must be 150 characters or fewer")
        String tagline,
        @Size(max = 500, message = "Address must be 500 characters or fewer")
        String address,
        @Size(max = 30, message = "Phone must be 30 characters or fewer")
        String phone,
        @Size(max = 120, message = "Email must be 120 characters or fewer")
        String email,
        @Size(max = 30, message = "GSTIN must be 30 characters or fewer")
        String gstin,
        @Size(max = 1000, message = "Logo URL is too long")
        String logoUrl,
        @Size(max = 120, message = "UPI ID must be 120 characters or fewer")
        String upiId,
        @Size(max = 20, message = "Invoice prefix must be 20 characters or fewer")
        String invoicePrefix,
        @Min(value = 1, message = "Invoice start number must be at least 1")
        Integer invoiceStartNumber,
        @Size(max = 20, message = "Quotation prefix must be 20 characters or fewer")
        String quotationPrefix,
        @DecimalMin(value = "0", message = "Default GST rate cannot be negative")
        @DecimalMax(value = "50", message = "Default GST rate cannot exceed 50")
        Double defaultGstRate,
        @Pattern(regexp = "intra|inter", message = "Default GST treatment must be intra or inter")
        String defaultTaxType,
        @Size(min = 3, max = 3, message = "Currency must be a 3-letter code")
        String currency,
        @Size(max = 2000, message = "Invoice terms are too long")
        String invoiceTerms,
        Boolean lowStockAlerts
) {
}
