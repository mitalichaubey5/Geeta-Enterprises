package com.geeta.enterprises.config;

import com.geeta.enterprises.exception.ServiceUnavailableException;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.firestore.Firestore;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.cloud.FirestoreClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Single Firebase Admin initialization point for the backend.
 * Credentials come from GOOGLE_APPLICATION_CREDENTIALS (or firebase.credentials-path),
 * falling back to Google Application Default Credentials.
 * Service account JSON is never logged or bundled with the application.
 */
@Component
public class FirebaseAdmin {

    private static final Logger log = LoggerFactory.getLogger(FirebaseAdmin.class);

    private final String projectId;
    private final boolean available;
    private final Firestore firestore;
    private final FirebaseAuth auth;

    public FirebaseAdmin(
            @Value("${firebase.enabled:true}") boolean enabled,
            @Value("${firebase.project-id}") String projectId,
            @Value("${firebase.credentials-path:}") String credentialsPath
    ) {
        this.projectId = projectId;
        Firestore resolvedFirestore = null;
        FirebaseAuth resolvedAuth = null;
        boolean ready = false;

        if (!enabled) {
            log.warn("Firebase Admin is disabled by configuration. Protected API calls will be rejected.");
        } else {
            try {
                GoogleCredentials credentials = loadCredentials(credentialsPath);
                FirebaseOptions options = FirebaseOptions.builder()
                        .setCredentials(credentials)
                        .setProjectId(projectId)
                        .build();
                FirebaseApp app = FirebaseApp.getApps().isEmpty()
                        ? FirebaseApp.initializeApp(options)
                        : FirebaseApp.getInstance();
                if (credentialsPath == null || credentialsPath.isBlank()) {
                    log.info("Firebase Admin is using Application Default Credentials.");
                }
                resolvedFirestore = FirestoreClient.getFirestore(app);
                resolvedAuth = FirebaseAuth.getInstance(app);
                ready = true;
                log.info("Firebase Admin initialized for project {}", projectId);
            } catch (Exception exception) {
                log.warn("Firebase Admin could not initialize. Protected API calls will be rejected. Cause: {}", exception.getClass().getSimpleName());
            }
        }

        this.available = ready;
        this.firestore = resolvedFirestore;
        this.auth = resolvedAuth;
    }

    private GoogleCredentials loadCredentials(String credentialsPath) throws java.io.IOException {
        if (credentialsPath != null && !credentialsPath.isBlank()) {
            Path path = Path.of(credentialsPath);
            if (Files.isRegularFile(path)) {
                try (InputStream stream = Files.newInputStream(path)) {
                    return GoogleCredentials.fromStream(stream);
                }
            }
            log.warn("Firebase credentials path was configured but is not readable. Falling back to Application Default Credentials without logging the path.");
        }
        return GoogleCredentials.getApplicationDefault();
    }

    public boolean isAvailable() {
        return available;
    }

    public String getProjectId() {
        return projectId;
    }

    public Firestore firestore() {
        if (!available || firestore == null) {
            throw new ServiceUnavailableException("The server cannot reach Firebase. Check Application Default Credentials on the host.");
        }
        return firestore;
    }

    public FirebaseAuth auth() {
        if (!available || auth == null) {
            throw new ServiceUnavailableException("The server cannot verify sign-in tokens. Check Application Default Credentials on the host.");
        }
        return auth;
    }
}
