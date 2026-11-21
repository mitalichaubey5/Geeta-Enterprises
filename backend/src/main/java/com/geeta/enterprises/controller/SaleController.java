package com.geeta.enterprises.controller;

import com.geeta.enterprises.dto.CancelRequest;
import com.geeta.enterprises.dto.PageResponse;
import com.geeta.enterprises.dto.SaleRequest;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.security.CurrentOwner;
import com.geeta.enterprises.service.SaleService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/sales")
public class SaleController {

    private final SaleService sales;

    public SaleController(SaleService sales) {
        this.sales = sales;
    }

    @GetMapping
    public Object list(
            Authentication authentication,
            @RequestParam(defaultValue = "500") int max,
            @RequestParam(required = false) Integer page,
            @RequestParam(defaultValue = "50") int size
    ) {
        AuthenticatedOwner owner = CurrentOwner.require(authentication);
        List<Map<String, Object>> rows = sales.list(owner, max);
        return page == null ? rows : PageResponse.of(rows, page, size);
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(Authentication authentication, @PathVariable String id) {
        return sales.get(CurrentOwner.require(authentication), id);
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> create(
            Authentication authentication,
            @Valid @RequestBody SaleRequest request
    ) {
        Map<String, Object> result = sales.create(CurrentOwner.require(authentication), request);
        return ResponseEntity.status(Boolean.TRUE.equals(result.get("duplicate")) ? HttpStatus.OK : HttpStatus.CREATED).body(result);
    }

    @PostMapping("/{id}/cancel")
    public Map<String, Object> cancel(
            Authentication authentication,
            @PathVariable String id,
            @Valid @RequestBody CancelRequest request
    ) {
        return sales.cancel(CurrentOwner.require(authentication), id, request.reason());
    }
}
