package com.clyvora.backend.service;

import java.time.LocalDate;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EventService {
        // ---------- manage events (coordinator / admin) ----------
    public List<Map<String, Object>> manage(int userId) {
        String role = roleOf(userId);
        if (role.equals("STUDENT")) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not allowed");
        return db.queryForList(
            "SELECT " + EVENT_COLUMNS + ", e.is_approved + 0 AS is_approved, u.full_name AS created_by, " +
            "(SELECT COUNT(*) FROM event_registrations r WHERE r.event_id = e.event_id AND r.status = 'WAITLISTED') AS waitlist_count, " +
            "(SELECT COUNT(*) FROM event_registrations r WHERE r.event_id = e.event_id AND r.attended = TRUE) AS attended_count " +
            "FROM events e LEFT JOIN departments d ON d.dept_id = e.dept_id JOIN users u ON u.user_id = e.created_by " +
            "WHERE ? = 'ADMIN' OR e.created_by = ? ORDER BY e.event_date DESC", role, userId);
    }

    @Transactional
    public void manageAction(int eventId, int userId, String action) {
        String role = roleOf(userId);
        if (role.equals("STUDENT")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Students cannot manage events");
        }
        if (!role.equals("ADMIN")) {
            Integer own = db.queryForObject(
                "SELECT COUNT(*) FROM events WHERE event_id = ? AND created_by = ?", Integer.class, eventId, userId);
            if (own == null || own == 0) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only manage your own events");
            }
        }
        switch (action == null ? "" : action) {
            case "approve":
                requireRole(userId, "ADMIN");
                db.update("UPDATE events SET is_approved = TRUE WHERE event_id = ?", eventId);
                break;
            case "close":
                db.update("UPDATE events SET registration_open = FALSE WHERE event_id = ?", eventId);
                break;
            case "reopen":
                db.update("UPDATE events SET registration_open = TRUE, completed = FALSE WHERE event_id = ?", eventId);
                break;
            case "complete":
                db.update("UPDATE events SET completed = TRUE, registration_open = FALSE WHERE event_id = ?", eventId);
                break;
            case "cancel":
                db.update("UPDATE events SET status = 'CANCELLED', registration_open = FALSE WHERE event_id = ?", eventId);
                db.update("INSERT INTO notifications (user_id, message) " +
                          "SELECT r.user_id, CONCAT('Event cancelled: ', e.title) FROM event_registrations r " +
                          "JOIN events e ON e.event_id = r.event_id " +
                          "WHERE r.event_id = ? AND r.status IN ('CONFIRMED','WAITLISTED')", eventId);
                break;
            default:
                throw bad("Unknown action");
        }
    }

    // ---------- attendance roster ----------
    public List<Map<String, Object>> roster(int eventId, int userId) {
        requireRole(userId, "TEACHER", "COORDINATOR", "ADMIN");
        return db.queryForList(
            "SELECT u.user_id, u.full_name, u.id_code, d.dept_code, r.status, r.attended + 0 AS attended " +
            "FROM event_registrations r JOIN users u ON u.user_id = r.user_id " +
            "LEFT JOIN departments d ON d.dept_id = u.dept_id " +
            "WHERE r.event_id = ? AND r.status <> 'CANCELLED' " +
            "ORDER BY (r.status = 'WAITLISTED'), r.registered_at, r.reg_id", eventId);
    }

    public void markAttendance(int eventId, int staffId, int targetUserId, boolean present) {
        requireRole(staffId, "TEACHER", "COORDINATOR", "ADMIN");
        int n = db.update("UPDATE event_registrations SET attended = ? " +
                          "WHERE event_id = ? AND user_id = ? AND status = 'CONFIRMED'",
            present, eventId, targetUserId);
        if (n == 0) throw bad("Only confirmed students can be marked present");
    }

    private final JdbcTemplate db;

    public EventService(JdbcTemplate db) {
        this.db = db;
    }

        private static final String STATUS_SQL =
        "CASE WHEN e.status = 'CANCELLED' THEN 'CANCELLED' " +
        "WHEN e.completed = TRUE OR e.event_date < CURDATE() THEN 'COMPLETED' " +
        "WHEN e.event_date = CURDATE() THEN 'ONGOING' ELSE 'UPCOMING' END";

    private static final String EVENT_COLUMNS =
        "e.event_id, e.title, e.description, e.category, e.venue, e.seat_limit, " +
        "DATE_FORMAT(e.event_date, '%Y-%m-%d') AS event_date, " +
        "TIME_FORMAT(e.start_time, '%H:%i') AS start_time, " +
        "TIME_FORMAT(e.end_time, '%H:%i') AS end_time, " +
        "e.registration_open + 0 AS registration_open, " +
        "d.dept_code, " + STATUS_SQL + " AS status, " +
        "(SELECT COUNT(*) FROM event_registrations r " +
        " WHERE r.event_id = e.event_id AND r.status = 'CONFIRMED') AS confirmed_count";

    // ---------- helpers ----------
    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private int num(String s, String message) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            throw bad(message);
        }
    }

    private String nul(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    private String roleOf(int userId) {
        List<String> r = db.queryForList("SELECT role FROM users WHERE user_id = ?", String.class, userId);
        if (r.isEmpty()) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unknown user");
        return r.get(0);
    }

    private void requireRole(int userId, String... allowed) {
        if (!Arrays.asList(allowed).contains(roleOf(userId))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not allowed to do this");
        }
    }

    private String titleOf(int eventId) {
        return db.queryForObject("SELECT title FROM events WHERE event_id = ?", String.class, eventId);
    }

    private void notifyUser(int userId, String message) {
        db.update("INSERT INTO notifications (user_id, message) VALUES (?, ?)", userId, message);
    }

    private String newPassCode() {
        return "CLY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    // ---------- browse, search, filter ----------
    public List<Map<String, Object>> list(int userId, String q, String category, String deptId, String date) {
        StringBuilder sql = new StringBuilder("SELECT " + EVENT_COLUMNS +
            ", (SELECT r.status FROM event_registrations r " +
            "   WHERE r.event_id = e.event_id AND r.user_id = ?) AS my_status " +
            "FROM events e LEFT JOIN departments d ON d.dept_id = e.dept_id " +
            "WHERE e.is_approved = TRUE");
        List<Object> args = new ArrayList<>();
        args.add(userId);
        if (q != null && !q.isBlank()) {
            sql.append(" AND e.title LIKE ?");
            args.add("%" + q.trim() + "%");
        }
        if (category != null && !category.isBlank()) {
            sql.append(" AND e.category = ?");
            args.add(category);
        }
        if (deptId != null && !deptId.isBlank()) {
            sql.append(" AND e.dept_id = ?");
            args.add(Integer.parseInt(deptId));
        }
        if (date != null && !date.isBlank()) {
            sql.append(" AND e.event_date = ?");
            args.add(date);
        }
        sql.append(" ORDER BY (e.event_date < CURDATE()), e.event_date, e.start_time");
        return db.queryForList(sql.toString(), args.toArray());
    }

    // ---------- participation history ----------
    public List<Map<String, Object>> my(int userId) {
        return db.queryForList(
            "SELECT " + EVENT_COLUMNS + ", r.status AS my_status, r.attended + 0 AS attended " +
            "FROM event_registrations r JOIN events e ON e.event_id = r.event_id " +
            "LEFT JOIN departments d ON d.dept_id = e.dept_id " +
            "WHERE r.user_id = ? AND r.status <> 'CANCELLED' ORDER BY e.event_date DESC", userId);
    }

    // ---------- create and approve ----------
    public void create(Map<String, String> b) {
        int userId = num(b.get("userId"), "Invalid user");
        String role = roleOf(userId);
        if (role.equals("STUDENT")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Students cannot create events");
        }
        String title = b.getOrDefault("title", "").trim();
        if (title.isEmpty()) throw bad("Title is required");
        try {
            LocalDate.parse(b.get("eventDate"));
        } catch (Exception e) {
            throw bad("Date must be in YYYY-MM-DD format");
        }
        int seats = num(b.get("seatLimit"), "Seat limit must be a number");
        if (seats < 1) throw bad("Seat limit must be at least 1");
        String dept = b.get("deptId");
        Integer deptId = (dept == null || dept.isBlank()) ? null : num(dept, "Invalid department");

        db.update("INSERT INTO events (title, description, category, dept_id, venue, event_date, " +
                  "start_time, end_time, seat_limit, is_approved, created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
            title, b.get("description"), b.get("category"), deptId, b.get("venue"), b.get("eventDate"),
            nul(b.get("startTime")), nul(b.get("endTime")), seats, role.equals("ADMIN"), userId);
    }

    public List<Map<String, Object>> pending(int userId) {
        requireRole(userId, "ADMIN");
        return db.queryForList(
            "SELECT " + EVENT_COLUMNS + ", u.full_name AS created_by FROM events e " +
            "LEFT JOIN departments d ON d.dept_id = e.dept_id JOIN users u ON u.user_id = e.created_by " +
            "WHERE e.is_approved = FALSE AND e.status <> 'CANCELLED' ORDER BY e.event_date");
    }

    public void approve(int eventId, int userId) {
        requireRole(userId, "ADMIN");
        db.update("UPDATE events SET is_approved = TRUE WHERE event_id = ?", eventId);
    }

    // ---------- register: seat limit, time-clash warning, waitlist, QR pass code ----------
    @Transactional
    public String register(int eventId, int userId, boolean force) {
                List<Integer> limit = db.queryForList(
            "SELECT seat_limit FROM events WHERE event_id = ? AND is_approved = TRUE " +
            "AND registration_open = TRUE AND status <> 'CANCELLED' AND event_date >= CURDATE() FOR UPDATE",
            Integer.class, eventId);
        if (limit.isEmpty()) throw bad("Registration is not open for this event");

        List<String> mine = db.queryForList(
            "SELECT status FROM event_registrations WHERE event_id = ? AND user_id = ?",
            String.class, eventId, userId);
        if (!mine.isEmpty() && !mine.get(0).equals("CANCELLED")) {
            throw bad("You have already registered for this event");
        }

        // Event conflict detection: same day and overlapping time
        if (!force) {
            List<String> clash = db.queryForList(
                "SELECT o.title FROM event_registrations r " +
                "JOIN events o ON o.event_id = r.event_id " +
                "JOIN events n ON n.event_id = ? " +
                "WHERE r.user_id = ? AND r.status IN ('CONFIRMED','WAITLISTED') " +
                "AND o.event_id <> n.event_id AND o.event_date = n.event_date " +
                "AND o.start_time < n.end_time AND o.end_time > n.start_time LIMIT 1",
                String.class, eventId, userId);
            if (!clash.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This event overlaps with \"" + clash.get(0) + "\", which you already registered for.");
            }
        }

        Integer confirmed = db.queryForObject(
            "SELECT COUNT(*) FROM event_registrations WHERE event_id = ? AND status = 'CONFIRMED'",
            Integer.class, eventId);
        String status = (confirmed != null && confirmed < limit.get(0)) ? "CONFIRMED" : "WAITLISTED";
        String code = newPassCode();

        if (mine.isEmpty()) {
            db.update("INSERT INTO event_registrations (event_id, user_id, status, pass_code) VALUES (?, ?, ?, ?)",
                eventId, userId, status, code);
        } else {
            db.update("UPDATE event_registrations SET status = ?, registered_at = NOW(), " +
                      "pass_code = COALESCE(pass_code, ?) WHERE event_id = ? AND user_id = ?",
                status, code, eventId, userId);
        }
        notifyUser(userId, status.equals("CONFIRMED")
            ? "You are registered for " + titleOf(eventId) + ". Your QR pass is ready."
            : "Event is full. You are on the waitlist for " + titleOf(eventId));
        return status;
    }

    // ---------- cancel and promote the next waitlisted student ----------
    @Transactional
    public void cancel(int eventId, int userId) {
        db.queryForList("SELECT event_id FROM events WHERE event_id = ? FOR UPDATE", Integer.class, eventId);

        List<String> mine = db.queryForList(
            "SELECT status FROM event_registrations WHERE event_id = ? AND user_id = ?",
            String.class, eventId, userId);
        if (mine.isEmpty() || mine.get(0).equals("CANCELLED")) {
            throw bad("You are not registered for this event");
        }
        db.update("UPDATE event_registrations SET status = 'CANCELLED' WHERE event_id = ? AND user_id = ?",
            eventId, userId);

        if (mine.get(0).equals("CONFIRMED")) {
            List<Integer> next = db.queryForList(
                "SELECT user_id FROM event_registrations WHERE event_id = ? AND status = 'WAITLISTED' " +
                "ORDER BY registered_at, reg_id LIMIT 1", Integer.class, eventId);
            if (!next.isEmpty()) {
                db.update("UPDATE event_registrations SET status = 'CONFIRMED' " +
                          "WHERE event_id = ? AND user_id = ?", eventId, next.get(0));
                notifyUser(next.get(0), "Good news! A seat opened up and you are now confirmed for "
                    + titleOf(eventId) + ". Your QR pass is ready.");
            }
        }
    }

    // ---------- QR pass ----------
    public Map<String, Object> pass(int eventId, int userId) {
        List<Map<String, Object>> rows = db.queryForList(
            "SELECT r.pass_code, r.status AS reg_status, r.attended + 0 AS attended, e.title, " +
            "DATE_FORMAT(e.event_date, '%d %b %Y') AS event_date, " +
            "TIME_FORMAT(e.start_time, '%H:%i') AS start_time, e.venue, u.full_name, u.id_code " +
            "FROM event_registrations r JOIN events e ON e.event_id = r.event_id " +
            "JOIN users u ON u.user_id = r.user_id WHERE r.event_id = ? AND r.user_id = ?",
            eventId, userId);
        if (rows.isEmpty() || "CANCELLED".equals(rows.get(0).get("reg_status"))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No active registration found");
        }
        Map<String, Object> row = new HashMap<>(rows.get(0));
        if (row.get("pass_code") == null) {   // registrations made before QR passes existed
            String code = newPassCode();
            db.update("UPDATE event_registrations SET pass_code = ? WHERE event_id = ? AND user_id = ?",
                code, eventId, userId);
            row.put("pass_code", code);
        }
        return row;
    }

    // ---------- attendance check-in (scan the pass) ----------
    @Transactional
    public Map<String, Object> checkIn(int staffId, String passCode) {
        requireRole(staffId, "TEACHER", "COORDINATOR", "ADMIN");
        String code = passCode == null ? "" : passCode.trim().toUpperCase();
        List<Map<String, Object>> rows = db.queryForList(
            "SELECT r.reg_id, r.status, r.attended + 0 AS attended, e.title, u.full_name, u.id_code " +
            "FROM event_registrations r JOIN events e ON e.event_id = r.event_id " +
            "JOIN users u ON u.user_id = r.user_id WHERE r.pass_code = ?", code);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Invalid pass code");

        Map<String, Object> row = rows.get(0);
        if (!"CONFIRMED".equals(row.get("status"))) throw bad("This pass is not confirmed");
        if (((Number) row.get("attended")).intValue() == 1) {
            throw bad(row.get("full_name") + " is already checked in");
        }
        db.update("UPDATE event_registrations SET attended = TRUE WHERE reg_id = ?", row.get("reg_id"));
        return Map.of("fullName", row.get("full_name"), "idCode", row.get("id_code"), "event", row.get("title"));
    }
}