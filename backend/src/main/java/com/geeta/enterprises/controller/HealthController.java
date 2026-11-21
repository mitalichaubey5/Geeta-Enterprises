package com.geeta.enterprises.controller;

import com.geeta.enterprises.config.FirebaseAdmin;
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

    public HealthController(FirebaseAdmin firebase) {
        this.firebase = firebase;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", "ok");
        response.put("service", "geeta-enterprises-api");
        response.put("timestamp", Instant.now().toString());
        response.put("firebaseConfigured", firebase.isAvailable());
        response.put("projectId", firebase.getProjectId());
        return response;
    }
}
