package com.geeta.enterprises.repository;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.util.CollectionNames;
import com.geeta.enterprises.util.Maps;
import com.google.cloud.firestore.DocumentReference;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Repository
public class ProductRepository extends FirestoreRepository {

    public ProductRepository(FirebaseAdmin firebase) {
        super(firebase);
    }

    public List<Map<String, Object>> list(AuthenticatedOwner owner, boolean includeInactive, int max) {
        return listOwner(CollectionNames.PRODUCTS, owner.uid(), max).stream()
                .filter(product -> includeInactive || !Boolean.FALSE.equals(product.get("active")))
                .sorted(Comparator.comparing(product -> Maps.string(product, "name").toLowerCase()))
                .toList();
    }

    public Map<String, Object> require(AuthenticatedOwner owner, String productId) {
        return requireOwned(CollectionNames.PRODUCTS, productId, owner.uid(), "Product not found.");
    }

    public String create(AuthenticatedOwner owner, Map<String, Object> payload) {
        payload.put("ownerId", owner.uid());
        return create(CollectionNames.PRODUCTS, payload);
    }

    public String createWithOpeningStock(AuthenticatedOwner owner, Map<String, Object> payload, double openingQuantity) {
        payload.put("ownerId", owner.uid());
        return inTransaction(transaction -> {
            DocumentReference productRef = newDocRef(CollectionNames.PRODUCTS);
            String productId = productRef.getId();
            transaction.set(productRef, payload);

            if (openingQuantity > 0) {
                Map<String, Object> history = new java.util.LinkedHashMap<>();
                history.put("ownerId", owner.uid());
                history.put("productId", productId);
                history.put("productName", Maps.string(payload, "name"));
                history.put("type", "opening");
                history.put("quantityChange", openingQuantity);
                history.put("previousQuantity", 0d);
                history.put("newQuantity", openingQuantity);
                history.put("reason", "Opening stock");
                history.put("referenceId", productId);
                history.put("referenceType", "product");
                history.put("createdAt", com.google.cloud.Timestamp.now());
                transaction.set(newDocRef(CollectionNames.STOCK_HISTORY), history);
            }

            return productId;
        });
    }

    public void update(AuthenticatedOwner owner, String productId, Map<String, Object> payload) {
        require(owner, productId);
        update(CollectionNames.PRODUCTS, productId, payload);
    }
}
