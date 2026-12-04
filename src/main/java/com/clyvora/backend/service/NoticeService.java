package com.clyvora.backend.service;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class NoticeService {

    private final JdbcTemplate db;
    private static final Set<String> CATEGORIES =
        Set.of("GENERAL", "EXAM", "HOLIDAY", "EVENT", "ASSIGNMENT");

    public NoticeService(JdbcTemplate db) {
        this.db = db;
    }

    // College-wide notices + notices for the user's own department
    public List<Map<String, Object>> list(int userId) {
        return db.queryForList(
            "SELECT n.notice_id, n.title, n.body, n.category, d.dept_code, u.full_name AS posted_by, " +
            "DATE_FORMAT(n.created_at, '%d %b %Y') AS posted_on " +
            "FROM notices n LEFT JOIN departments d ON d.dept_id = n.dept_id " +
            "JOIN users u ON u.user_id = n.posted_by " +
            "WHERE n.dept_id IS NULL OR n.dept_id = (SELECT dept_id FROM users WHERE user_id = ?) " +
            "ORDER BY n.created_at DESC, n.notice_id DESC", userId);
    }

    public void create(Map<String, String> b) {
        int userId = Integer.parseInt(b.get("userId"));
        List<String> role = db.queryForList("SELECT role FROM users WHERE user_id = ?", String.class, userId);
        if (role.isEmpty() || role.get(0).equals("STUDENT")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Only teachers, coordinators and admins can post notices");
        }
        String title = b.getOrDefault("title", "").trim();
        String body = b.getOrDefault("body", "").trim();
        if (title.isEmpty() || body.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Title and message are required");
        }
        String category = b.getOrDefault("category", "GENERAL");
        if (!CATEGORIES.contains(category)) category = "GENERAL";
        String dept = b.get("deptId");
        Integer deptId = (dept == null || dept.isBlank()) ? null : Integer.parseInt(dept);

        db.update("INSERT INTO notices (title, body, category, dept_id, posted_by) VALUES (?,?,?,?,?)",
            title, body, category, deptId, userId);
    }
}