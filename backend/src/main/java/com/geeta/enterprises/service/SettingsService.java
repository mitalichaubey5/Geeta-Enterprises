package com.geeta.enterprises.service;

import com.geeta.enterprises.dto.SettingsRequest;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.SettingsRepository;
import com.geeta.enterprises.util.Text;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class SettingsService {

    private final SettingsRepository settingsRepository;

    public SettingsService(SettingsRepository settingsRepository) {
        this.settingsRepository = settingsRepository;
    }

    public Map<String, Object> get(AuthenticatedOwner owner) {
        return settingsRepository.getOrCreate(owner);
    }

    public Map<String, Object> update(AuthenticatedOwner owner, SettingsRequest request) {
        settingsRepository.getOrCreate(owner);
        Map<String, Object> patch = new LinkedHashMap<>();

        putText(patch, "shopName", request.shopName(), 120);
        putText(patch, "tagline", request.tagline(), 150);
        putText(patch, "address", request.address(), 500);
        putText(patch, "phone", request.phone(), 30);
        putText(patch, "email", request.email(), 120);
        putText(patch, "gstin", request.gstin(), 30);
        putText(patch, "logoUrl", request.logoUrl(), 1000);
        putText(patch, "upiId", request.upiId(), 120);
        if (request.invoicePrefix() != null) {
            String prefix = Text.clean(request.invoicePrefix(), 20);
            patch.put("invoicePrefix", prefix.isBlank() ? "GE" : prefix);
        }
        if (request.invoiceStartNumber() != null) {
            patch.put("invoiceStartNumber", request.invoiceStartNumber());
        }
        if (request.quotationPrefix() != null) {
            String prefix = Text.clean(request.quotationPrefix(), 20);
            patch.put("quotationPrefix", prefix.isBlank() ? "QTN" : prefix);
        }
        if (request.defaultGstRate() != null) {
            patch.put("defaultGstRate", request.defaultGstRate());
        }
        if (request.defaultTaxType() != null) {
            patch.put("defaultTaxType", Text.clean(request.defaultTaxType(), 20));
        }
        putText(patch, "currency", request.currency(), 3);
        putText(patch, "invoiceTerms", request.invoiceTerms(), 2000);
        if (request.lowStockAlerts() != null) {
            patch.put("lowStockAlerts", request.lowStockAlerts());
        }

        if (!patch.isEmpty()) {
            settingsRepository.update(owner, patch);
        }
        return settingsRepository.getOrCreate(owner);
    }

    private void putText(Map<String, Object> patch, String key, String value, int max) {
        if (value != null) {
            patch.put(key, Text.clean(value, max));
        }
    }
}
