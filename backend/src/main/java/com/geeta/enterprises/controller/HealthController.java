package com.geeta.enterprises.controller;

import com.geeta.enterprises.config.FirebaseAdmin;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class HealthController {

    private final FirebaseAdmin firebase;
    private final String serviceName;
    private final boolean includeFirebaseStatus;
    private final boolean includeProjectId;

    public HealthController(
            FirebaseAdmin firebase,
            @Value("${app.health.service-name:geeta-enterprises-api}") String serviceName,
            @Value("${app.health.include-firebase-status:true}") boolean includeFirebaseStatus,
            @Value("${app.health.include-project-id:true}") boolean includeProjectId
    ) {
        this.firebase = firebase;
        this.serviceName = serviceName;
        this.includeFirebaseStatus = includeFirebaseStatus;
        this.includeProjectId = includeProjectId;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", "ok");
        response.put("service", serviceName);
        response.put("timestamp", Instant.now().toString());
        if (includeFirebaseStatus) {
            response.put("firebaseConfigured", firebase.isAvailable());
        }
        if (includeProjectId) {
            response.put("projectId", firebase.getProjectId());
        }
        return response;
    }
}
