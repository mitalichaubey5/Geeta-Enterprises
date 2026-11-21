package com.geeta.enterprises.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SaleRequest(
        @NotEmpty(message = "Add at least one product to the bill")
        List<@Valid SaleItemRequest> items,
        @NotNull(message = "Customer details are required")
        @Valid
        CustomerRequest customer,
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
        String notes,
        @Size(max = 200, message = "Quotation id is too long")
        String quotationId,
        @DecimalMin(value = "0", message = "Invoice discount cannot be negative")
        Double invoiceDiscount,
        @Pattern(regexp = "intra|inter", message = "GST treatment must be intra or inter")
        String taxType
) {
}
