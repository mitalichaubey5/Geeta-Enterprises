package com.geeta.enterprises.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record StockAdjustmentRequest(
        @NotNull(message = "Quantity change is required")
        Double quantityChange,
        @NotBlank(message = "A reason is required for a stock adjustment")
        @Size(max = 300, message = "Reason must be 300 characters or fewer")
        String reason,
        @Size(max = 40, message = "Adjustment type must be 40 characters or fewer")
        String type
) {
}
