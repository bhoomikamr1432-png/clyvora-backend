package com.clyvora.backend.service;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class StatsService {

    private final JdbcTemplate db;

    public StatsService(JdbcTemplate db) {
        this.db = db;
    }

    private int count(String sql) {
        Integer n = db.queryForObject(sql, Integer.class);
        return n == null ? 0 : n;
    }

    public Map<String, Object> stats(int userId) {
        List<String> role = db.queryForList("SELECT role FROM users WHERE user_id = ?", String.class, userId);
        if (role.isEmpty() || role.get(0).equals("STUDENT")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not allowed");
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("students", count("SELECT COUNT(*) FROM users WHERE role = 'STUDENT'"));
        m.put("staff", count("SELECT COUNT(*) FROM users WHERE role <> 'STUDENT'"));
        m.put("events", count("SELECT COUNT(*) FROM events WHERE is_approved = TRUE AND status <> 'CANCELLED'"));
        m.put("pendingEvents", count("SELECT COUNT(*) FROM events WHERE is_approved = FALSE AND status <> 'CANCELLED'"));
        m.put("registrations", count("SELECT COUNT(*) FROM event_registrations WHERE status = 'CONFIRMED'"));
        m.put("waitlisted", count("SELECT COUNT(*) FROM event_registrations WHERE status = 'WAITLISTED'"));
        m.put("checkedIn", count("SELECT COUNT(*) FROM event_registrations WHERE attended = TRUE"));
        m.put("byDept", db.queryForList(
            "SELECT d.dept_code, COUNT(u.user_id) AS students FROM departments d " +
            "LEFT JOIN users u ON u.dept_id = d.dept_id AND u.role = 'STUDENT' " +
            "GROUP BY d.dept_id, d.dept_code ORDER BY d.dept_id"));
        m.put("topEvents", db.queryForList(
            "SELECT e.title, COUNT(r.reg_id) AS registrations FROM events e " +
            "LEFT JOIN event_registrations r ON r.event_id = e.event_id AND r.status = 'CONFIRMED' " +
            "WHERE e.status <> 'CANCELLED' GROUP BY e.event_id, e.title ORDER BY registrations DESC LIMIT 5"));
        return m;
    }
}