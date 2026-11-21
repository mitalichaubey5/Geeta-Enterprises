package com.geeta.enterprises.repository;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.util.CollectionNames;
import com.geeta.enterprises.util.Maps;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.Map;

@Repository
public class SettingsRepository extends FirestoreRepository {

    public SettingsRepository(FirebaseAdmin firebase) {
        super(firebase);
    }

    public static Map<String, Object> defaults(String ownerId) {
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("ownerId", ownerId);
        settings.put("shopName", "Geeta Enterprises");
        settings.put("tagline", "Glass · Aluminium · Hardware");
        settings.put("address", "");
        settings.put("phone", "");
        settings.put("email", "");
        settings.put("gstin", "");
        settings.put("logoUrl", "");
        settings.put("upiId", "");
        settings.put("invoicePrefix", "GE");
        settings.put("invoiceStartNumber", 1);
        settings.put("invoiceCounter", 0);
        settings.put("quotationPrefix", "QTN");
        settings.put("quotationCounter", 0);
        settings.put("defaultGstRate", 18);
        settings.put("defaultTaxType", "intra");
        settings.put("currency", "INR");
        settings.put("invoiceTerms", "Goods once sold will not be taken back. Thank you for your business.");
        settings.put("lowStockAlerts", true);
        return settings;
    }

    public Map<String, Object> getOrCreate(AuthenticatedOwner owner) {
        var snapshot = get(CollectionNames.SETTINGS, owner.uid());
        Map<String, Object> settings = defaults(owner.uid());
        if (snapshot.exists()) {
            Map<String, Object> stored = Maps.document(snapshot);
            if (stored != null) {
                settings.putAll(stored);
                settings.put("ownerId", owner.uid());
            }
        } else {
            settings.put("createdAt", com.google.cloud.Timestamp.now());
            settings.put("updatedAt", com.google.cloud.Timestamp.now());
            try {
                reference(CollectionNames.SETTINGS, owner.uid()).set(settings).get(20, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new com.geeta.enterprises.exception.ServiceUnavailableException("The settings request was interrupted.", exception);
            } catch (Exception exception) {
                throw new com.geeta.enterprises.exception.ServiceUnavailableException("Settings could not be initialized.", exception);
            }
        }
        return settings;
    }

    public void update(AuthenticatedOwner owner, Map<String, Object> patch) {
        patch.put("ownerId", owner.uid());
        patch.put("updatedAt", com.google.cloud.Timestamp.now());
        try {
            reference(CollectionNames.SETTINGS, owner.uid()).set(patch, com.google.cloud.firestore.SetOptions.merge())
                    .get(20, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new com.geeta.enterprises.exception.ServiceUnavailableException("The settings request was interrupted.", exception);
        } catch (Exception exception) {
            throw new com.geeta.enterprises.exception.ServiceUnavailableException("Settings could not be saved.", exception);
        }
    }
}
