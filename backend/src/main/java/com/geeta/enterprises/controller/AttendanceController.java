package com.geeta.enterprises.controller;

import com.geeta.enterprises.dto.AttendanceRequest;
import com.geeta.enterprises.dto.PageResponse;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.security.CurrentOwner;
import com.geeta.enterprises.service.AttendanceService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/attendance")
public class AttendanceController {

    private final AttendanceService attendance;

    public AttendanceController(AttendanceService attendance) {
        this.attendance = attendance;
    }

    @GetMapping
    public Object list(
            Authentication authentication,
            @RequestParam(defaultValue = "") String date,
            @RequestParam(defaultValue = "") String month,
            @RequestParam(defaultValue = "1000") int max,
            @RequestParam(required = false) Integer page,
            @RequestParam(defaultValue = "100") int size
    ) {
        AuthenticatedOwner owner = CurrentOwner.require(authentication);
        List<Map<String, Object>> rows = attendance.list(owner, date, month, max);
        return page == null ? rows : PageResponse.of(rows, page, size);
    }

    @PostMapping
    public Map<String, Object> save(
            Authentication authentication,
            @Valid @RequestBody AttendanceRequest request
    ) {
        return attendance.save(CurrentOwner.require(authentication), request);
    }

    @GetMapping("/summary")
    public Map<String, Object> summary(
            Authentication authentication,
            @RequestParam(defaultValue = "") String month,
            @RequestParam(defaultValue = "2000") int max
    ) {
        return attendance.summary(CurrentOwner.require(authentication), month, max);
    }
}
