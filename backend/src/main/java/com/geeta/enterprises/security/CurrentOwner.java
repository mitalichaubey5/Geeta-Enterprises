package com.geeta.enterprises.security;

import com.geeta.enterprises.exception.UnauthorizedException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import org.springframework.security.core.Authentication;

public final class CurrentOwner {

    private CurrentOwner() {
    }

    public static AuthenticatedOwner require(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthenticatedOwner owner)) {
            throw new UnauthorizedException("Sign in is required.");
        }
        return owner;
    }
}
