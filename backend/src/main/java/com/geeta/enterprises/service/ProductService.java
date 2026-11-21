package com.geeta.enterprises.service;

import com.geeta.enterprises.exception.BadRequestException;
import com.geeta.enterprises.exception.NotFoundException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.ProductRepository;
import com.geeta.enterprises.repository.SettingsRepository;
import com.geeta.enterprises.util.CollectionNames;
import com.geeta.enterprises.util.Maps;
import com.geeta.enterprises.util.Numbers;
import com.geeta.enterprises.util.Text;
import com.geeta.enterprises.util.Transactions;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class ProductService {

    private static final Logger log = LoggerFactory.getLogger(ProductService.class);
    private static final Set<String> CATEGORIES = Set.of("Glass", "Aluminium", "Hardware", "Other");
    private static final Set<String> UNITS = Set.of("Piece", "Square Feet", "Feet", "Kilogram", "Sheet", "Bundle", "Metre", "Other");

    private final ProductRepository products;
    private final SettingsRepository settingsRepository;
    private final NotificationService notifications;

    public ProductService(ProductRepository products, SettingsRepository settingsRepository, NotificationService notifications) {
        this.products = products;
        this.settingsRepository = settingsRepository;
        this.notifications = notifications;
    }

    public List<Map<String, Object>> list(AuthenticatedOwner owner, boolean includeInactive, int max) {
        return products.list(owner, includeInactive, max);
    }

    public Map<String, Object> get(AuthenticatedOwner owner, String productId) {
        return products.require(owner, productId);
    }

    public Map<String, Object> create(AuthenticatedOwner owner, com.geeta.enterprises.dto.ProductRequest request) {
        Map<String, Object> settings = settingsRepository.getOrCreate(owner);
        Map<String, Object> payload = buildPayload(request, Map.of(), Maps.number(settings, "defaultGstRate", 18), true);
        payload.put("createdAt", Timestamp.now());
        payload.put("updatedAt", Timestamp.now());
        String id = products.createWithOpeningStock(owner, payload, Maps.number(payload, "quantity"));
        payload.put("id", id);
        syncQuietly(owner);
        return payload;
    }

    public Map<String, Object> update(AuthenticatedOwner owner, String productId, com.geeta.enterprises.dto.ProductRequest request) {
        Map<String, Object> result = products.inTransaction(transaction -> {
            DocumentReference productRef = products.docRef(CollectionNames.PRODUCTS, productId);
            DocumentSnapshot snapshot = Transactions.get(transaction, productRef);
            if (!snapshot.exists()) {
                throw new NotFoundException("Product not found.");
            }
            Map<String, Object> current = Maps.document(snapshot);
            if (!owner.uid().equals(Maps.string(current, "ownerId"))) {
                throw new NotFoundException("Product not found.");
            }

            Map<String, Object> payload = buildPayload(request, current, Maps.number(current, "gstRate", 18), false);
            payload.put("updatedAt", Timestamp.now());

            double previousQuantity = Numbers.round2(Maps.number(current, "quantity"));
            double nextQuantity = Numbers.round2(Maps.number(payload, "quantity"));
            if (Double.compare(previousQuantity, nextQuantity) != 0) {
                String reason = Text.clean(request.stockReason(), 300);
                if (reason.isBlank()) {
                    throw new BadRequestException("A reason is required when the stock quantity changes.");
                }

                Map<String, Object> history = new LinkedHashMap<>();
                history.put("ownerId", owner.uid());
                history.put("productId", productId);
                history.put("productName", Maps.string(payload, "name"));
                history.put("type", "adjustment");
                history.put("quantityChange", Numbers.round2(nextQuantity - previousQuantity));
                history.put("previousQuantity", previousQuantity);
                history.put("newQuantity", nextQuantity);
                history.put("reason", reason);
                history.put("referenceId", productId);
                history.put("referenceType", "product");
                history.put("createdAt", Timestamp.now());
                transaction.set(products.newDocRef(CollectionNames.STOCK_HISTORY), history);
            }

            transaction.update(productRef, payload);
            current.putAll(payload);
            current.put("id", productId);
            return current;
        });

        syncQuietly(owner);
        return result;
    }

    public Map<String, Object> setActive(AuthenticatedOwner owner, String productId, boolean active) {
        Map<String, Object> current = products.require(owner, productId);
        products.update(owner, productId, Map.of("active", active, "updatedAt", Timestamp.now()));
        current.put("active", active);
        syncQuietly(owner);
        return current;
    }

    public Map<String, Object> adjustStock(AuthenticatedOwner owner, String productId, com.geeta.enterprises.dto.StockAdjustmentRequest request) {
        double change = Numbers.round2(request.quantityChange());
        if (change == 0) {
            throw new BadRequestException("Enter a stock quantity to add or remove.");
        }
        String reason = Text.clean(request.reason(), 300);
        if (reason.isBlank()) {
            throw new BadRequestException("A reason is required for a manual stock change.");
        }
        String type = Text.clean(request.type(), 40);
        if (type.isBlank()) {
            type = "adjustment";
        }

        final String finalType = type;
        Map<String, Object> result = products.inTransaction(transaction -> {
            DocumentReference productRef = products.docRef(CollectionNames.PRODUCTS, productId);
            DocumentSnapshot snapshot = Transactions.get(transaction, productRef);
            if (!snapshot.exists()) {
                throw new NotFoundException("Product not found.");
            }
            Map<String, Object> product = Maps.document(snapshot);
            if (!owner.uid().equals(Maps.string(product, "ownerId"))) {
                throw new NotFoundException("Product not found.");
            }

            double previous = Numbers.round2(Maps.number(product, "quantity"));
            double next = Numbers.round2(previous + change);
            if (next < 0) {
                throw new BadRequestException("This change would make stock negative.");
            }

            boolean low = next <= Maps.number(product, "minimumStock");
            transaction.update(productRef, Map.of(
                    "quantity", next,
                    "isLowStock", low,
                    "updatedAt", Timestamp.now()
            ));

            Map<String, Object> history = new LinkedHashMap<>();
            history.put("ownerId", owner.uid());
            history.put("productId", productId);
            history.put("productName", Maps.string(product, "name"));
            history.put("type", finalType);
            history.put("quantityChange", change);
            history.put("previousQuantity", previous);
            history.put("newQuantity", next);
            history.put("reason", reason);
            history.put("referenceId", productId);
            history.put("referenceType", "product");
            history.put("createdAt", Timestamp.now());
            transaction.set(products.newDocRef(CollectionNames.STOCK_HISTORY), history);

            return Map.of(
                    "productId", productId,
                    "previousQuantity", previous,
                    "newQuantity", next,
                    "isLowStock", low
            );
        });

        syncQuietly(owner);
        return result;
    }

    private Map<String, Object> buildPayload(
            com.geeta.enterprises.dto.ProductRequest request,
            Map<String, Object> current,
            double defaultGstRate,
            boolean creating
    ) {
        String name = Text.clean(request.name() != null ? request.name() : current.get("name"), 120);
        if (name.isBlank()) {
            throw new BadRequestException("Product name is required.");
        }

        String category = Text.clean(request.category() != null ? request.category() : current.get("category"), 50);
        if (category.isBlank()) {
            category = "Other";
        }
        if (!CATEGORIES.contains(category)) {
            throw new BadRequestException("Choose a valid product category.");
        }

        String unit = Text.clean(request.unit() != null ? request.unit() : current.get("unit"), 40);
        if (unit.isBlank()) {
            unit = "Piece";
        }
        if (!UNITS.contains(unit)) {
            throw new BadRequestException("Choose a valid unit of measurement.");
        }

        double quantity = request.quantity() != null ? request.quantity() : Maps.number(current, "quantity");
        double purchasePrice = request.purchasePrice() != null ? request.purchasePrice() : Maps.number(current, "purchasePrice");
        double sellingPrice = request.sellingPrice() != null ? request.sellingPrice() : Maps.number(current, "sellingPrice");
        double minimumStock = request.minimumStock() != null ? request.minimumStock() : Maps.number(current, "minimumStock");
        double gstRate = request.gstRate() != null ? request.gstRate() : Maps.number(current, "gstRate", defaultGstRate);

        if (quantity < 0 || purchasePrice < 0 || sellingPrice < 0 || minimumStock < 0) {
            throw new BadRequestException("Product quantities and prices cannot be negative.");
        }
        if (gstRate < 0 || gstRate > 50) {
            throw new BadRequestException("GST rate must be between 0 and 50.");
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", name);
        payload.put("code", Text.clean(request.code() != null ? request.code() : current.get("code"), 50));
        payload.put("category", category);
        payload.put("description", Text.clean(request.description() != null ? request.description() : current.get("description"), 500));
        payload.put("unit", unit);
        payload.put("quantity", Numbers.round2(quantity));
        payload.put("purchasePrice", Numbers.round2(purchasePrice));
        payload.put("sellingPrice", Numbers.round2(sellingPrice));
        payload.put("minimumStock", Numbers.round2(minimumStock));
        payload.put("gstRate", Numbers.round2(gstRate));
        payload.put("hsnCode", Text.clean(request.hsnCode() != null ? request.hsnCode() : current.get("hsnCode"), 30));
        payload.put("supplierName", Text.clean(request.supplierName() != null ? request.supplierName() : current.get("supplierName"), 120));
        payload.put("supplierPhone", Text.clean(request.supplierPhone() != null ? request.supplierPhone() : current.get("supplierPhone"), 30));
        payload.put("isLowStock", Numbers.round2(quantity) <= Numbers.round2(minimumStock));
        if (creating) {
            payload.put("active", true);
        } else if (request.active() != null) {
            payload.put("active", request.active());
        }
        return payload;
    }

    private void syncQuietly(AuthenticatedOwner owner) {
        try {
            notifications.sync(owner);
        } catch (RuntimeException exception) {
            log.warn("Low-stock notification sync failed after a product change: {}", exception.getClass().getSimpleName());
        }
    }
}
