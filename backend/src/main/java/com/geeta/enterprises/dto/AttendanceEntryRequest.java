package com.geeta.enterprises.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AttendanceEntryRequest(
        @NotBlank(message = "Worker is required")
        @Size(max = 200, message = "Worker id is too long")
        String workerId,
        @NotBlank(message = "Attendance status is required")
        @Pattern(regexp = "Present|Absent|Half-day", message = "Attendance status must be Present, Absent or Half-day")
        String status,
        @Size(max = 300, message = "Note must be 300 characters or fewer")
        String note
) {
}
