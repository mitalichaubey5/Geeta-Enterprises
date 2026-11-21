package com.geeta.enterprises.repository;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.util.CollectionNames;
import com.geeta.enterprises.util.Maps;
import com.google.cloud.Timestamp;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Repository
public class SaleRepository extends FirestoreRepository {

    public SaleRepository(FirebaseAdmin firebase) {
        super(firebase);
    }

    public List<Map<String, Object>> list(AuthenticatedOwner owner, int max) {
        return listOwnerOrdered(CollectionNames.SALES, owner.uid(), "billDate", true, max).stream()
                .sorted(Comparator.comparing((Map<String, Object> sale) -> {
                    Timestamp timestamp = Maps.timestamp(sale, "billDate");
                    return timestamp == null ? Timestamp.ofTimeSecondsAndNanos(0, 0) : timestamp;
                }).reversed())
                .toList();
    }

    public Map<String, Object> require(AuthenticatedOwner owner, String saleId) {
        return requireOwned(CollectionNames.SALES, saleId, owner.uid(), "Sale not found.");
    }

    public List<Map<String, Object>> listInvoices(AuthenticatedOwner owner, int max) {
        return listOwnerOrdered(CollectionNames.INVOICES, owner.uid(), "billDate", true, max).stream()
                .sorted(Comparator.comparing((Map<String, Object> invoice) -> {
                    Timestamp timestamp = Maps.timestamp(invoice, "billDate");
                    return timestamp == null ? Timestamp.ofTimeSecondsAndNanos(0, 0) : timestamp;
                }).reversed())
                .toList();
    }

    public Map<String, Object> requireInvoice(AuthenticatedOwner owner, String invoiceId) {
        return requireOwned(CollectionNames.INVOICES, invoiceId, owner.uid(), "Invoice not found.");
    }
}
