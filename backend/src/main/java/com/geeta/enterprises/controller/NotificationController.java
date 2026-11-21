package com.geeta.enterprises.controller;

import com.geeta.enterprises.dto.PageResponse;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.security.CurrentOwner;
import com.geeta.enterprises.service.NotificationService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notifications;

    public NotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    public Object list(
            Authentication authentication,
            @RequestParam(defaultValue = "300") int max,
            @RequestParam(required = false) Integer page,
            @RequestParam(defaultValue = "50") int size
    ) {
        AuthenticatedOwner owner = CurrentOwner.require(authentication);
        List<Map<String, Object>> rows = notifications.list(owner, max);
        return page == null ? rows : PageResponse.of(rows, page, size);
    }

    @PatchMapping("/{id}/read")
    public Map<String, Object> markRead(Authentication authentication, @PathVariable String id) {
        notifications.markRead(CurrentOwner.require(authentication), id, true);
        return Map.of("notificationId", id, "read", true);
    }

    @PatchMapping("/{id}/unread")
    public Map<String, Object> markUnread(Authentication authentication, @PathVariable String id) {
        notifications.markRead(CurrentOwner.require(authentication), id, false);
        return Map.of("notificationId", id, "read", false);
    }

    @PatchMapping("/read-all")
    public Map<String, Object> markAllRead(Authentication authentication) {
        int updated = notifications.markAllRead(CurrentOwner.require(authentication));
        return Map.of("updated", updated);
    }

    @PostMapping("/sync")
    public Map<String, Object> sync(Authentication authentication) {
        return notifications.sync(CurrentOwner.require(authentication));
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(Authentication authentication, @PathVariable String id) {
        notifications.delete(CurrentOwner.require(authentication), id);
        return Map.of("notificationId", id, "deleted", true);
    }
}
