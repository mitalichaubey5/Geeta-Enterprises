package com.geeta.enterprises.model;

import java.util.Map;

public record AuthenticatedOwner(
        String uid,
        String email,
        String displayName,
        String role,
        Map<String, Object> owner
) {
}
