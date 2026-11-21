package com.geeta.enterprises.service;

import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.SaleRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class InvoiceService {

    private final SaleRepository sales;

    public InvoiceService(SaleRepository sales) {
        this.sales = sales;
    }

    public List<Map<String, Object>> list(AuthenticatedOwner owner, int max) {
        return sales.listInvoices(owner, max);
    }

    public Map<String, Object> get(AuthenticatedOwner owner, String invoiceId) {
        return sales.requireInvoice(owner, invoiceId);
    }
}
