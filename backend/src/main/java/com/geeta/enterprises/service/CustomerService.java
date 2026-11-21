package com.geeta.enterprises.service;

import com.geeta.enterprises.dto.CustomerRequest;
import com.geeta.enterprises.exception.BadRequestException;
import com.geeta.enterprises.exception.NotFoundException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.CustomerRepository;
import com.geeta.enterprises.util.Maps;
import com.geeta.enterprises.util.Text;
import com.google.cloud.Timestamp;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class CustomerService {

    private final CustomerRepository customers;

    public CustomerService(CustomerRepository customers) {
        this.customers = customers;
    }

    public List<Map<String, Object>> list(AuthenticatedOwner owner, int max) {
        return customers.list(owner, max);
    }

    public Map<String, Object> create(AuthenticatedOwner owner, CustomerRequest request) {
        String name = Text.clean(request.name(), 120);
        String phone = Text.clean(request.phone(), 30);
        if (name.isBlank() && phone.isBlank()) {
            throw new BadRequestException("Customer name or phone is required.");
        }
        return customers.findByPhone(owner, phone).orElseGet(() -> {
            Map<String, Object> payload = payload(request);
            payload.put("createdAt", Timestamp.now());
            String id = customers.create(owner, payload);
            payload.put("id", id);
            return payload;
        });
    }

    public Map<String, Object> update(AuthenticatedOwner owner, String customerId, CustomerRequest request) {
        Map<String, Object> current = customers.list(owner, 1000).stream()
                .filter(customer -> customerId.equals(Maps.string(customer, "id")))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Customer not found."));
        String name = Text.clean(request.name() != null ? request.name() : current.get("name"), 120);
        String phone = Text.clean(request.phone() != null ? request.phone() : current.get("phone"), 30);
        if (name.isBlank() && phone.isBlank()) {
            throw new BadRequestException("Customer name or phone is required.");
        }
        Map<String, Object> payload = payload(request);
        payload.put("updatedAt", Timestamp.now());
        customers.update(owner, customerId, payload);
        current.putAll(payload);
        return current;
    }

    /**
     * Creates or refreshes a lightweight customer directory entry after a sale.
     * Failures here never roll back the financial transaction.
     */
    public String upsert(AuthenticatedOwner owner, CustomerRequest request) {
        String name = Text.clean(request.name(), 120);
        String phone = Text.clean(request.phone(), 30);
        if (name.isBlank() && phone.isBlank()) {
            return null;
        }
        return customers.findByPhone(owner, phone).map(existing -> {
            Map<String, Object> payload = payload(request);
            payload.put("updatedAt", Timestamp.now());
            customers.update(owner, Maps.string(existing, "id"), payload);
            return Maps.string(existing, "id");
        }).orElseGet(() -> {
            Map<String, Object> payload = payload(request);
            payload.put("createdAt", Timestamp.now());
            return customers.create(owner, payload);
        });
    }

    private Map<String, Object> payload(CustomerRequest request) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", Text.clean(request.name(), 120));
        payload.put("phone", Text.clean(request.phone(), 30));
        payload.put("gstin", Text.clean(request.gstin(), 30));
        payload.put("address", Text.clean(request.address(), 300));
        return payload;
    }
}
