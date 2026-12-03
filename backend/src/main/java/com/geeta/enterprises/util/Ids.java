package com.geeta.enterprises.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import com.geeta.enterprises.exception.BadRequestException;

public final class Ids {

    private static final String CUSTOMER_PHONE_KEY_DOMAIN = "geeta.customer.phone.v1";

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

    /**
     * Deterministic owner-scoped reservation id for a canonical phone number.
     * Length-prefixed fields avoid ambiguity between the owner UID and phone.
     * The full digest is retained; the raw phone number is never part of the id.
     */
    public static String customerPhoneKeyId(String ownerId, String canonicalPhone) {
        String owner = Text.clean(ownerId);
        String phone = Text.clean(canonicalPhone);
        if (owner.isBlank()) {
            throw new BadRequestException("A valid owner is required.");
        }
        if (!phone.matches("\\d+")) {
            throw new BadRequestException("A canonical phone number is required.");
        }
        String encoded = CUSTOMER_PHONE_KEY_DOMAIN
                + "|owner=" + owner.length() + ":" + owner
                + "|phone=" + phone.length() + ":" + phone;
        return "cph_" + sha256(encoded);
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
