package com.geeta.enterprises.service;

import com.geeta.enterprises.dto.CustomerRequest;
import com.geeta.enterprises.dto.PageResponse;
import com.geeta.enterprises.exception.BadRequestException;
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

    public PageResponse<Map<String, Object>> listPage(AuthenticatedOwner owner, int page, int size) {
        return customers.page(owner, page, size);
    }

    public Map<String, Object> create(AuthenticatedOwner owner, CustomerRequest request) {
        String name = Text.clean(request.name(), 120);
        String phone = CustomerRepository.normalisePhone(request.phone());
        if (name.isBlank() && phone.isBlank()) {
            throw new BadRequestException("Customer name or phone is required.");
        }
        Map<String, Object> payload = payload(name, phone, request.gstin(), request.address());
        payload.put("createdAt", Timestamp.now());
        if (phone.isBlank()) {
            String id = customers.create(owner, payload);
            payload.put("id", id);
            return payload;
        }
        return customers.createWithReservation(owner, payload);
    }

    public Map<String, Object> update(AuthenticatedOwner owner, String customerId, CustomerRequest request) {
        return customers.updateWithReservation(owner, customerId, current -> resolveUpdate(current, request));
    }

    /**
     * Creates or refreshes a lightweight customer directory entry after a sale.
     * Failures here never roll back the financial transaction.
     */
    public String upsert(AuthenticatedOwner owner, CustomerRequest request) {
        String name = Text.clean(request.name(), 120);
        String phone = CustomerRepository.normalisePhone(request.phone());
        if (name.isBlank() && phone.isBlank()) {
            return null;
        }
        Map<String, Object> payload = payload(name, phone, request.gstin(), request.address());
        if (phone.isBlank()) {
            payload.put("createdAt", Timestamp.now());
            return customers.create(owner, payload);
        }
        payload.put("updatedAt", Timestamp.now());
        return customers.upsertWithReservation(owner, payload);
    }

    private Map<String, Object> resolveUpdate(Map<String, Object> current, CustomerRequest request) {
        String currentName = Maps.string(current, "name");
        String currentPhone = CustomerRepository.normalisePhone(Maps.string(current, "phone"));
        String name = request.name() == null ? currentName : Text.clean(request.name(), 120);
        String phone = request.phone() == null
                ? currentPhone
                : CustomerRepository.normalisePhone(request.phone());
        if (name.isBlank() && phone.isBlank()) {
            throw new BadRequestException("Customer name or phone is required.");
        }
        String gstin = request.gstin() == null ? Maps.string(current, "gstin") : request.gstin();
        String address = request.address() == null ? Maps.string(current, "address") : request.address();
        Map<String, Object> payload = payload(name, phone, gstin, address);
        payload.put("updatedAt", Timestamp.now());
        return payload;
    }

    private Map<String, Object> payload(String name, String phone, String gstin, String address) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", Text.clean(name, 120));
        payload.put("phone", CustomerRepository.normalisePhone(phone));
        payload.put("gstin", Text.clean(gstin, 30));
        payload.put("address", Text.clean(address, 300));
        return payload;
    }
}
