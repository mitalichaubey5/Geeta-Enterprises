package com.geeta.enterprises.service;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.exception.ForbiddenException;
import com.geeta.enterprises.exception.ServiceUnavailableException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.util.Maps;
import com.geeta.enterprises.util.Text;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.firebase.auth.FirebaseToken;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.TimeUnit;

@Service
public class OwnerAuthorizationService {

    private final FirebaseAdmin firebase;

    public OwnerAuthorizationService(FirebaseAdmin firebase) {
        this.firebase = firebase;
    }

    public AuthenticatedOwner requireOwner(FirebaseToken token) {
        String uid = token.getUid();
        DocumentSnapshot snapshot;
        try {
            snapshot = firebase.firestore().collection("owners").document(uid).get().get(15, TimeUnit.SECONDS);
        } catch (Exception exception) {
            throw new ServiceUnavailableException("The server could not verify owner access.", exception);
        }

        if (!snapshot.exists()) {
            throw new ForbiddenException("This account is not provisioned as an owner. Create owners/" + uid + " in Firebase Console.");
        }

        Map<String, Object> owner = Maps.document(snapshot);
        String role = Text.clean(owner.get("role"));
        boolean active = Boolean.TRUE.equals(owner.get("active"));
        if (!"owner".equals(role) || !active) {
            throw new ForbiddenException("This account does not have an active owner role.");
        }

        return new AuthenticatedOwner(
                uid,
                Text.clean(token.getEmail()),
                Text.clean(token.getName()),
                role,
                Maps.sanitizedMap(owner)
        );
    }
}
