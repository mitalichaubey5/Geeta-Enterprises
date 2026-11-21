package com.geeta.enterprises.dto;

import jakarta.validation.constraints.Size;

public record WorkerRequest(
        @Size(max = 120, message = "Worker name must be 120 characters or fewer")
        String name,
        @Size(max = 30, message = "Phone must be 30 characters or fewer")
        String phone,
        @Size(max = 20, message = "Joining date must be YYYY-MM-DD")
        String joiningDate,
        @Size(max = 500, message = "Notes must be 500 characters or fewer")
        String notes,
        Boolean active
) {
}
