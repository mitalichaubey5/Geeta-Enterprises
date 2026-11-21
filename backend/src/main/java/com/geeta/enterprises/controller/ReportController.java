package com.geeta.enterprises.controller;

import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.security.CurrentOwner;
import com.geeta.enterprises.service.ReportService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    @GetMapping("/sales")
    public Map<String, Object> sales(
            Authentication authentication,
            @RequestParam(defaultValue = "") String from,
            @RequestParam(defaultValue = "") String to
    ) {
        return reports.salesReport(CurrentOwner.require(authentication), from, to);
    }

    @GetMapping("/inventory")
    public Map<String, Object> inventory(Authentication authentication) {
        return reports.inventoryReport(CurrentOwner.require(authentication));
    }

    @GetMapping("/payments")
    public Map<String, Object> payments(
            Authentication authentication,
            @RequestParam(defaultValue = "") String from,
            @RequestParam(defaultValue = "") String to
    ) {
        return reports.paymentsReport(CurrentOwner.require(authentication), from, to);
    }

    @GetMapping("/attendance")
    public Map<String, Object> attendance(
            Authentication authentication,
            @RequestParam(defaultValue = "") String month
    ) {
        return reports.attendanceReport(CurrentOwner.require(authentication), month);
    }

    @GetMapping("/stock-history")
    public Map<String, Object> stockHistory(
            Authentication authentication,
            @RequestParam(defaultValue = "") String productId,
            @RequestParam(defaultValue = "") String from,
            @RequestParam(defaultValue = "") String to
    ) {
        return reports.stockHistoryReport(CurrentOwner.require(authentication), productId, from, to);
    }
}
