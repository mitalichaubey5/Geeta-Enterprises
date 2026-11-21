package com.geeta.enterprises.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record QuotationRequest(
        @NotEmpty(message = "Add at least one product to the quotation")
        List<@Valid QuotationItemRequest> items,
        @NotNull(message = "Customer details are required")
        @Valid
        CustomerRequest customer,
        @Size(max = 1000, message = "Notes must be 1000 characters or fewer")
        String notes,
        @Size(max = 20, message = "Valid-until date must be YYYY-MM-DD")
        String validUntil,
        @Size(max = 20, message = "Status is invalid")
        String status
) {
}
