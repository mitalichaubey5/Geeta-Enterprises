package com.geeta.enterprises.controller;

import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.security.CurrentOwner;
import com.geeta.enterprises.service.DashboardService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardService dashboard;

    public DashboardController(DashboardService dashboard) {
        this.dashboard = dashboard;
    }

    @GetMapping("/summary")
    public Map<String, Object> summary(Authentication authentication) {
        return dashboard.summary(CurrentOwner.require(authentication));
    }

    @GetMapping("/recent-sales")
    public List<Map<String, Object>> recentSales(
            Authentication authentication,
            @RequestParam(defaultValue = "8") int limit
    ) {
        return dashboard.recentSales(CurrentOwner.require(authentication), limit);
    }

    @GetMapping("/low-stock")
    public List<Map<String, Object>> lowStock(
            Authentication authentication,
            @RequestParam(defaultValue = "50") int limit
    ) {
        return dashboard.lowStock(CurrentOwner.require(authentication), limit);
    }
}
