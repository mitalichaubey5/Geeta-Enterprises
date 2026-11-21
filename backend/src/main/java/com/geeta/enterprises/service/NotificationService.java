package com.geeta.enterprises.service;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.exception.BadRequestException;
import com.geeta.enterprises.exception.ServiceUnavailableException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.NotificationRepository;
import com.geeta.enterprises.repository.ProductRepository;
import com.geeta.enterprises.util.CollectionNames;
import com.geeta.enterprises.util.Maps;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.WriteBatch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final FirebaseAdmin firebase;
    private final NotificationRepository notificationRepository;
    private final ProductRepository productRepository;

    public NotificationService(FirebaseAdmin firebase, NotificationRepository notificationRepository, ProductRepository productRepository) {
        this.firebase = firebase;
        this.notificationRepository = notificationRepository;
        this.productRepository = productRepository;
    }

    public List<Map<String, Object>> list(AuthenticatedOwner owner, int max) {
        sync(owner);
        return notificationRepository.list(owner, max);
    }

    public void markRead(AuthenticatedOwner owner, String notificationId, boolean read) {
        notificationRepository.require(owner, notificationId);
        Map<String, Object> patch = new LinkedHashMap<>();
        patch.put("read", read);
        patch.put("readAt", read ? Timestamp.now() : null);
        notificationRepository.set(notificationId, patch, true);
    }

    public int markAllRead(AuthenticatedOwner owner) {
        List<Map<String, Object>> notifications = notificationRepository.list(owner, 500);
        List<Map<String, Object>> unread = notifications.stream()
                .filter(notification -> !Boolean.TRUE.equals(notification.get("read")))
                .toList();
        if (unread.isEmpty()) {
            return 0;
        }
        WriteBatch batch = firebase.firestore().batch();
        for (Map<String, Object> notification : unread) {
            batch.update(
                    firebase.firestore().collection(CollectionNames.NOTIFICATIONS).document(Maps.string(notification, "id")),
                    Map.of("read", true, "readAt", Timestamp.now())
            );
        }
        commit(batch);
        return unread.size();
    }

    public void delete(AuthenticatedOwner owner, String notificationId) {
        notificationRepository.require(owner, notificationId);
        notificationRepository.delete(notificationId);
    }

    public Map<String, Object> sync(AuthenticatedOwner owner) {
        List<Map<String, Object>> products = productRepository.list(owner, true, 1000);
        List<Map<String, Object>> notifications = notificationRepository.list(owner, 1000);
        Map<String, Map<String, Object>> existingByKey = new LinkedHashMap<>();
        for (Map<String, Object> notification : notifications) {
            String key = Maps.string(notification, "dedupeKey");
            if (!key.isBlank()) {
                existingByKey.putIfAbsent(key, notification);
            }
        }

        WriteBatch batch = firebase.firestore().batch();
        int created = 0;
        int resolved = 0;

        for (Map<String, Object> product : products) {
            String productId = Maps.string(product, "id");
            String key = key(productId);
            Map<String, Object> existing = existingByKey.get(key);
            boolean active = !Boolean.FALSE.equals(product.get("active"));
            boolean low = active && isLowStock(product);
            String notificationId = existing == null ? key : Maps.string(existing, "id");

            if (existing == null) {
                DocumentSnapshot target = notificationRepository.getById(notificationId);
                if (!canWriteLowStockNotification(target, owner.uid())) {
                    log.warn("Skipping low-stock notification {} because it belongs to another owner.", notificationId);
                    continue;
                }
            }

            if (low && (existing == null || Boolean.TRUE.equals(existing.get("read")))) {
                batch.set(firebase.firestore().collection(CollectionNames.NOTIFICATIONS).document(notificationId), lowStockPayload(owner, product));
                created++;
            } else if (!low && existing != null && !Boolean.TRUE.equals(existing.get("read"))) {
                batch.update(
                        firebase.firestore().collection(CollectionNames.NOTIFICATIONS).document(notificationId),
                        Map.of("read", true, "readAt", Timestamp.now(), "resolvedAt", Timestamp.now())
                );
                resolved++;
            }
        }

        if (created == 0 && resolved == 0) {
            return Map.of("created", 0, "resolved", 0);
        }
        commit(batch);
        return Map.of("created", created, "resolved", resolved);
    }

    public static String key(String productId) {
        return "lowstock_" + productId;
    }

    /**
     * A missing notification document is safe to create. An existing document is
     * only safe to update when it belongs to the authenticated owner.
     */
    public static boolean canWriteLowStockNotification(DocumentSnapshot snapshot, String ownerId) {
        if (snapshot == null || !snapshot.exists()) {
            return true;
        }
        Map<String, Object> data = Maps.document(snapshot);
        return data != null && ownerId.equals(Maps.string(data, "ownerId"));
    }

    public static boolean isLowStock(Map<String, Object> product) {
        return Maps.number(product, "quantity") <= Maps.number(product, "minimumStock");
    }

    public static Map<String, Object> lowStockPayload(AuthenticatedOwner owner, Map<String, Object> product) {
        if (!owner.uid().equals(Maps.string(product, "ownerId"))) {
            throw new BadRequestException("Product does not belong to this owner.");
        }
        double quantity = Maps.number(product, "quantity");
        double minimum = Maps.number(product, "minimumStock");
        String productId = Maps.string(product, "id");
        String name = Maps.string(product, "name", "Product");
        String unit = Maps.string(product, "unit", "unit");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("ownerId", owner.uid());
        payload.put("type", "low-stock");
        payload.put("severity", quantity <= 0 ? "danger" : "warning");
        payload.put("title", quantity <= 0 ? "Product out of stock" : "Low stock warning");
        payload.put("message", name + " is at " + quantity + " " + unit + ". Minimum: " + minimum + ".");
        payload.put("productId", productId);
        payload.put("dedupeKey", key(productId));
        payload.put("read", false);
        payload.put("createdAt", Timestamp.now());
        return payload;
    }

    private void commit(WriteBatch batch) {
        try {
            batch.commit().get(25, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("The notification update was interrupted.", exception);
        } catch (Exception exception) {
            throw new ServiceUnavailableException("Notifications could not be updated.", exception);
        }
    }
}
