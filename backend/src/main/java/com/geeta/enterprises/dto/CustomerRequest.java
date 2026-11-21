package com.geeta.enterprises.dto;

import jakarta.validation.constraints.Size;

public record CustomerRequest(
        @Size(max = 120, message = "Customer name must be 120 characters or fewer")
        String name,
        @Size(max = 30, message = "Phone must be 30 characters or fewer")
        String phone,
        @Size(max = 30, message = "GSTIN must be 30 characters or fewer")
        String gstin,
        @Size(max = 300, message = "Address must be 300 characters or fewer")
        String address
) {
}
