package com.geeta.enterprises.controller;

import com.geeta.enterprises.dto.CancelRequest;
import com.geeta.enterprises.dto.ConvertQuotationRequest;
import com.geeta.enterprises.dto.PageResponse;
import com.geeta.enterprises.dto.QuotationRequest;
import com.geeta.enterprises.dto.QuotationStatusRequest;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.security.CurrentOwner;
import com.geeta.enterprises.service.QuotationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/quotations")
public class QuotationController {

    private final QuotationService quotations;

    public QuotationController(QuotationService quotations) {
        this.quotations = quotations;
    }

    @GetMapping
    public Object list(
            Authentication authentication,
            @RequestParam(defaultValue = "300") int max,
            @RequestParam(required = false) Integer page,
            @RequestParam(defaultValue = "50") int size
    ) {
        AuthenticatedOwner owner = CurrentOwner.require(authentication);
        List<Map<String, Object>> rows = quotations.list(owner, max);
        return page == null ? rows : PageResponse.of(rows, page, size);
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(Authentication authentication, @PathVariable String id) {
        return quotations.get(CurrentOwner.require(authentication), id);
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> create(
            Authentication authentication,
            @Valid @RequestBody QuotationRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(quotations.create(CurrentOwner.require(authentication), request));
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(
            Authentication authentication,
            @PathVariable String id,
            @Valid @RequestBody QuotationRequest request
    ) {
        return quotations.update(CurrentOwner.require(authentication), id, request);
    }

    @PatchMapping("/{id}/status")
    public Map<String, Object> status(
            Authentication authentication,
            @PathVariable String id,
            @Valid @RequestBody QuotationStatusRequest request
    ) {
        return quotations.updateStatus(CurrentOwner.require(authentication), id, request.status());
    }

    @PostMapping("/{id}/convert")
    public ResponseEntity<Map<String, Object>> convert(
            Authentication authentication,
            @PathVariable String id,
            @Valid @RequestBody ConvertQuotationRequest request
    ) {
        Map<String, Object> result = quotations.convert(CurrentOwner.require(authentication), id, request);
        return ResponseEntity.status(Boolean.TRUE.equals(result.get("duplicate")) ? HttpStatus.OK : HttpStatus.CREATED).body(result);
    }

    @PostMapping("/{id}/cancel")
    public Map<String, Object> cancel(
            Authentication authentication,
            @PathVariable String id,
            @Valid @RequestBody CancelRequest request
    ) {
        return quotations.cancel(CurrentOwner.require(authentication), id, request.reason());
    }
}
