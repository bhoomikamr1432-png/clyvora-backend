package com.clyvora.backend.controller;

import java.util.*;
import org.springframework.web.bind.annotation.*;
import com.clyvora.backend.service.NotificationService;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notifications;

    public NotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    public List<Map<String, Object>> list(@RequestParam("userId") int userId) {
        return notifications.list(userId);
    }

    @GetMapping("/unread-count")
    public Map<String, Object> unread(@RequestParam("userId") int userId) {
        return Map.of("count", notifications.unreadCount(userId));
    }

    @PostMapping("/read-all")
    public Map<String, Object> readAll(@RequestBody Map<String, String> b) {
        notifications.markAllRead(Integer.parseInt(b.get("userId")));
        return Map.of("message", "Done");
    }
}