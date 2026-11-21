package com.geeta.enterprises;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"firebase.enabled=false"}
)
class HealthEndpointTest {

    @LocalServerPort
    int port;

    @Autowired
    TestRestTemplate rest;

    @Test
    void healthEndpointIsPublicAndReportsConfiguration() {
        ResponseEntity<Map> response = rest.getForEntity("http://localhost:" + port + "/api/health", Map.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("ok", response.getBody().get("status"));
        assertEquals("geeta-enterprises-api", response.getBody().get("service"));
        assertEquals(Boolean.FALSE, response.getBody().get("firebaseConfigured"));
    }

    @Test
    void protectedEndpointRejectsRequestsWithoutAToken() {
        ResponseEntity<Map> response = rest.getForEntity("http://localhost:" + port + "/api/auth/me", Map.class);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertEquals(503, response.getBody().get("status"));
        assertEquals("/api/auth/me", response.getBody().get("path"));
        assertEquals("Service Unavailable", response.getBody().get("error"));
    }
}
