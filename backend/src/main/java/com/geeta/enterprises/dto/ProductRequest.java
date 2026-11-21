package com.geeta.enterprises.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;

public record ProductRequest(
        @Size(max = 120, message = "Product name must be 120 characters or fewer")
        String name,
        @Size(max = 50, message = "Product code must be 50 characters or fewer")
        String code,
        @Size(max = 50, message = "Category must be 50 characters or fewer")
        String category,
        @Size(max = 500, message = "Description must be 500 characters or fewer")
        String description,
        @Size(max = 40, message = "Unit must be 40 characters or fewer")
        String unit,
        @DecimalMin(value = "0", message = "Quantity cannot be negative")
        Double quantity,
        @DecimalMin(value = "0", message = "Purchase price cannot be negative")
        Double purchasePrice,
        @DecimalMin(value = "0", message = "Selling price cannot be negative")
        Double sellingPrice,
        @DecimalMin(value = "0", message = "Minimum stock cannot be negative")
        Double minimumStock,
        @DecimalMin(value = "0", message = "GST rate cannot be negative")
        @DecimalMax(value = "50", message = "GST rate cannot exceed 50")
        Double gstRate,
        @Size(max = 30, message = "HSN code must be 30 characters or fewer")
        String hsnCode,
        @Size(max = 120, message = "Supplier name must be 120 characters or fewer")
        String supplierName,
        @Size(max = 30, message = "Supplier phone must be 30 characters or fewer")
        String supplierPhone,
        @Size(max = 300, message = "Stock change reason must be 300 characters or fewer")
        String stockReason,
        Boolean active
) {
}
