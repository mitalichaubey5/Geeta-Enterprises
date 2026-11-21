package com.geeta.enterprises.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ConvertQuotationRequest(
        @NotBlank(message = "An idempotency key is required")
        @Size(max = 200, message = "Idempotency key is too long")
        String idempotencyKey,
        @DecimalMin(value = "0", message = "Amount received cannot be negative")
        Double amountReceived,
        @Size(max = 40, message = "Payment method must be 40 characters or fewer")
        String paymentMethod,
        @Size(max = 20, message = "Bill date must be YYYY-MM-DD")
        String billDate,
        @Size(max = 1000, message = "Notes must be 1000 characters or fewer")
        String notes
) {
}
