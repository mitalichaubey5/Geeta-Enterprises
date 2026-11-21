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
public class QuotationRepository extends FirestoreRepository {

    public QuotationRepository(FirebaseAdmin firebase) {
        super(firebase);
    }

    public List<Map<String, Object>> list(AuthenticatedOwner owner, int max) {
        return listOwnerOrdered(CollectionNames.QUOTATIONS, owner.uid(), "createdAt", true, max).stream()
                .sorted(Comparator.comparing((Map<String, Object> quotation) -> {
                    Timestamp timestamp = Maps.timestamp(quotation, "createdAt");
                    return timestamp == null ? Timestamp.ofTimeSecondsAndNanos(0, 0) : timestamp;
                }).reversed())
                .toList();
    }

    public Map<String, Object> require(AuthenticatedOwner owner, String quotationId) {
        return requireOwned(CollectionNames.QUOTATIONS, quotationId, owner.uid(), "Quotation not found.");
    }
}
