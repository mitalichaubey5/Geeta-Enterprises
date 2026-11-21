package com.geeta.enterprises.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record QuotationItemRequest(
        @NotBlank(message = "Product is required")
        @Size(max = 200, message = "Product id is too long")
        String productId,
        @NotNull(message = "Quantity is required")
        @DecimalMin(value = "0", inclusive = false, message = "Quantity must be greater than zero")
        Double quantity,
        @DecimalMin(value = "0", message = "Discount cannot be negative")
        Double discount,
        @DecimalMin(value = "0", message = "Rate cannot be negative")
        Double rate,
        @DecimalMin(value = "0", message = "GST rate cannot be negative")
        @DecimalMax(value = "50", message = "GST rate cannot exceed 50")
        Double gstRate
) {
}
