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
public class StockHistoryRepository extends FirestoreRepository {

    public StockHistoryRepository(FirebaseAdmin firebase) {
        super(firebase);
    }

    public List<Map<String, Object>> list(AuthenticatedOwner owner, String productId, int max) {
        if (productId == null || productId.isBlank()) {
            return listOwnerOrdered(CollectionNames.STOCK_HISTORY, owner.uid(), "createdAt", true, max).stream()
                    .sorted(Comparator.comparing((Map<String, Object> record) -> {
                        Timestamp timestamp = Maps.timestamp(record, "createdAt");
                        return timestamp == null ? Timestamp.ofTimeSecondsAndNanos(0, 0) : timestamp;
                    }).reversed())
                    .toList();
        }
        return listOwnerFiltered(CollectionNames.STOCK_HISTORY, owner.uid(), Map.of("productId", productId), max).stream()
                .filter(record -> productId.equals(Maps.string(record, "productId")))
                .sorted(Comparator.comparing((Map<String, Object> record) -> {
                    Timestamp timestamp = Maps.timestamp(record, "createdAt");
                    return timestamp == null ? Timestamp.ofTimeSecondsAndNanos(0, 0) : timestamp;
                }).reversed())
                .toList();
    }
}
