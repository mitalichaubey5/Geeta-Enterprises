package com.geeta.enterprises.controller;

import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.security.CurrentOwner;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    @GetMapping("/me")
    public Map<String, Object> me(Authentication authentication) {
        AuthenticatedOwner owner = CurrentOwner.require(authentication);
        Map<String, Object> response = new LinkedHashMap<>(owner.owner());
        response.put("uid", owner.uid());
        response.put("email", owner.email());
        response.put("displayName", owner.displayName());
        response.put("role", owner.role());
        return response;
    }
}
