package com.clyvora.backend.service;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class NotificationService {

    private final JdbcTemplate db;

    public NotificationService(JdbcTemplate db) {
        this.db = db;
    }

    public List<Map<String, Object>> list(int userId) {
        return db.queryForList(
            "SELECT notif_id, message, is_read + 0 AS is_read, " +
            "DATE_FORMAT(created_at, '%d %b, %h:%i %p') AS created_at " +
            "FROM notifications WHERE user_id = ? ORDER BY created_at DESC, notif_id DESC LIMIT 50", userId);
    }

    public int unreadCount(int userId) {
        Integer n = db.queryForObject(
            "SELECT COUNT(*) FROM notifications WHERE user_id = ? AND is_read = FALSE", Integer.class, userId);
        return n == null ? 0 : n;
    }

    public void markAllRead(int userId) {
        db.update("UPDATE notifications SET is_read = TRUE WHERE user_id = ?", userId);
    }
}