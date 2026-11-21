package com.geeta.enterprises.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record QuotationStatusRequest(
        @NotBlank(message = "Status is required")
        @Size(max = 20, message = "Status is invalid")
        String status
) {
}
