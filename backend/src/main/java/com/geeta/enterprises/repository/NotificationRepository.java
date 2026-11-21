package com.geeta.enterprises.repository;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.util.CollectionNames;
import com.geeta.enterprises.util.Maps;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.SetOptions;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Repository
public class NotificationRepository extends FirestoreRepository {

    public NotificationRepository(FirebaseAdmin firebase) {
        super(firebase);
    }

    public List<Map<String, Object>> list(AuthenticatedOwner owner, int max) {
        return listOwnerOrdered(CollectionNames.NOTIFICATIONS, owner.uid(), "createdAt", true, max).stream()
                .sorted(Comparator.comparing((Map<String, Object> notification) -> {
                    Timestamp timestamp = Maps.timestamp(notification, "createdAt");
                    return timestamp == null ? Timestamp.ofTimeSecondsAndNanos(0, 0) : timestamp;
                }).reversed())
                .toList();
    }

    public Map<String, Object> require(AuthenticatedOwner owner, String notificationId) {
        return requireOwned(CollectionNames.NOTIFICATIONS, notificationId, owner.uid(), "Notification not found.");
    }

    public DocumentSnapshot getById(String notificationId) {
        return get(CollectionNames.NOTIFICATIONS, notificationId);
    }

    public void set(String notificationId, Map<String, Object> payload, boolean merge) {
        try {
            var ref = reference(CollectionNames.NOTIFICATIONS, notificationId);
            if (merge) {
                ref.set(payload, SetOptions.merge()).get(20, TimeUnit.SECONDS);
            } else {
                ref.set(payload).get(20, TimeUnit.SECONDS);
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new com.geeta.enterprises.exception.ServiceUnavailableException("The database request was interrupted.", exception);
        } catch (Exception exception) {
            throw new com.geeta.enterprises.exception.ServiceUnavailableException("The notification could not be saved.", exception);
        }
    }

    public void delete(String notificationId) {
        try {
            reference(CollectionNames.NOTIFICATIONS, notificationId).delete().get(20, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new com.geeta.enterprises.exception.ServiceUnavailableException("The database request was interrupted.", exception);
        } catch (Exception exception) {
            throw new com.geeta.enterprises.exception.ServiceUnavailableException("The notification could not be deleted.", exception);
        }
    }
}
