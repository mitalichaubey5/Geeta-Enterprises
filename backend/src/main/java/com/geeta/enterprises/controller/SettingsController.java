package com.geeta.enterprises.controller;

import com.geeta.enterprises.dto.SettingsRequest;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.security.CurrentOwner;
import com.geeta.enterprises.service.SettingsService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/settings")
public class SettingsController {

    private final SettingsService settings;

    public SettingsController(SettingsService settings) {
        this.settings = settings;
    }

    @GetMapping
    public Map<String, Object> get(Authentication authentication) {
        return settings.get(CurrentOwner.require(authentication));
    }

    @PutMapping
    public Map<String, Object> update(
            Authentication authentication,
            @Valid @RequestBody SettingsRequest request
    ) {
        return settings.update(CurrentOwner.require(authentication), request);
    }
}
