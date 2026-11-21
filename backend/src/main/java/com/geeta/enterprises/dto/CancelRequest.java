package com.geeta.enterprises.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CancelRequest(
        @NotBlank(message = "A cancellation reason is required")
        @Size(max = 500, message = "Cancellation reason must be 500 characters or fewer")
        String reason
) {
}
