package com.geeta.enterprises.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;

import java.util.List;

public record AttendanceRequest(
        @NotBlank(message = "Attendance date is required")
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "Attendance date must be YYYY-MM-DD")
        String date,
        @NotEmpty(message = "Choose attendance for at least one worker")
        List<@Valid AttendanceEntryRequest> entries
) {
}
