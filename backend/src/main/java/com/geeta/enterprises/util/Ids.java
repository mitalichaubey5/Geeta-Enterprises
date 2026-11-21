package com.geeta.enterprises.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import com.geeta.enterprises.exception.BadRequestException;

public final class Ids {

    private Ids() {
    }

    /**
     * Converts a client retry key into a deterministic Firestore document id.
     * Hashing prevents unsafe path characters while keeping retries idempotent.
     */
    public static String saleId(String ownerId, String idempotencyKey) {
        String key = Text.clean(idempotencyKey);
        if (key.isBlank() || key.length() > 200) {
            throw new BadRequestException("A valid idempotencyKey is required.");
        }
        return "sale_" + sha256(ownerId + ":" + key).substring(0, 40);
    }

    public static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
