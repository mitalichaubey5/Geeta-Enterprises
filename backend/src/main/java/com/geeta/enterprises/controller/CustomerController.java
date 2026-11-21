package com.geeta.enterprises.controller;

import com.geeta.enterprises.dto.CustomerRequest;
import com.geeta.enterprises.dto.PageResponse;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.security.CurrentOwner;
import com.geeta.enterprises.service.CustomerService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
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
@RequestMapping("/api/customers")
public class CustomerController {

    private final CustomerService customers;

    public CustomerController(CustomerService customers) {
        this.customers = customers;
    }

    @GetMapping
    public Object list(
            Authentication authentication,
            @RequestParam(defaultValue = "500") int max,
            @RequestParam(required = false) Integer page,
            @RequestParam(defaultValue = "50") int size
    ) {
        AuthenticatedOwner owner = CurrentOwner.require(authentication);
        List<Map<String, Object>> rows = customers.list(owner, max);
        return page == null ? rows : PageResponse.of(rows, page, size);
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> create(
            Authentication authentication,
            @Valid @RequestBody CustomerRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(customers.create(CurrentOwner.require(authentication), request));
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(
            Authentication authentication,
            @PathVariable String id,
            @Valid @RequestBody CustomerRequest request
    ) {
        return customers.update(CurrentOwner.require(authentication), id, request);
    }
}
