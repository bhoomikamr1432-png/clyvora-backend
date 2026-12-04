package com.clyvora.backend.service;

import java.security.SecureRandom;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    private final JdbcTemplate db;
    private final JavaMailSender mailSender;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final SecureRandom random = new SecureRandom();

    @Value("${spring.mail.username:}")
    private String mailFrom;

    // CSE: 25suubecs + 4 digits | AIML: 25suubeaml + 3 digits
    // DS: 25suubeds + 3 digits | Staff: suufac001, suucor001, suuadm001
    private static final Pattern ID_FORMAT = Pattern.compile(
            "^(25suubecs\\d{4}|25suubeaml\\d{3}|25suubeds\\d{3}|suu(fac|cor|adm)\\d{3})$");
    private static final Pattern SECTION_FORMAT = Pattern.compile("^(0[1-9]|[12][0-9]|30)$");
    private static final Pattern PHONE_FORMAT = Pattern.compile("^\\d{10}$");
    private static final Pattern EMAIL_FORMAT = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    public AuthService(JdbcTemplate db, JavaMailSender mailSender) {
        this.db = db;
        this.mailSender = mailSender;
    }

    private String clean(String s) {
        return s == null ? "" : s.trim().toLowerCase();
    }

    public Map<String, Object> checkId(String raw) {
        String id = clean(raw);
        if (!ID_FORMAT.matcher(id).matches()) {
            return Map.of("status", "INVALID_FORMAT");
        }
        List<String> roles = db.queryForList(
                "SELECT role FROM valid_ids WHERE id_code = ?", String.class, id);
        if (roles.isEmpty()) {
            return Map.of("status", "NOT_FOUND");
        }
        Integer n = db.queryForObject(
                "SELECT COUNT(*) FROM users WHERE id_code = ?", Integer.class, id);
        boolean registered = n != null && n > 0;
        return Map.of("status", registered ? "REGISTERED" : "FIRST_LOGIN",
                "role", roles.get(0));
    }

    public void setPassword(String rawId, String fullName, String email,
                            String phone, String semesterRaw, String sectionRaw, String password) {
        String id = clean(rawId);
        Map<String, Object> status = checkId(id);
        if (!"FIRST_LOGIN".equals(status.get("status"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This ID cannot be registered");
        }
        if (fullName == null || fullName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Full name is required");
        }
        String cleanEmail = email == null ? "" : email.trim();
        if (!EMAIL_FORMAT.matcher(cleanEmail).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid email address");
        }
        String cleanPhone = phone == null ? "" : phone.replaceAll("\\s+", "");
        if (!PHONE_FORMAT.matcher(cleanPhone).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid 10-digit phone number");
        }

        String role = String.valueOf(status.get("role"));
        Integer semester = null;
        String section = null;

        if ("STUDENT".equals(role)) {
            try {
                int sem = Integer.parseInt(semesterRaw == null ? "" : semesterRaw.trim());
                if (sem < 1 || sem > 8) {
                    throw new NumberFormatException();
                }
                semester = sem;
            } catch (NumberFormatException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid semester (enter 1 to 8)");
            }

            String sec = sectionRaw == null ? "" : sectionRaw.trim();
            if (!SECTION_FORMAT.matcher(sec).matches()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid section");
            }
            section = sec;
        }

        if (password == null || password.length() < 6) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Password must be at least 6 characters");
        }

        db.update(
                "INSERT INTO users (id_code, full_name, email, phone, semester, section, password_hash, role, dept_id) " +
                        "SELECT id_code, ?, ?, ?, ?, ?, ?, role, dept_id FROM valid_ids WHERE id_code = ?",
                fullName.trim(), cleanEmail, cleanPhone, semester, section, encoder.encode(password), id);
    }

    public Map<String, Object> login(String rawId, String password) {
        String id = clean(rawId);
        List<Map<String, Object>> rows = db.queryForList(
                "SELECT u.user_id, u.id_code, u.full_name, u.role, u.email, u.phone, u.semester, u.section, d.dept_code, u.password_hash " +
                        "FROM users u LEFT JOIN departments d ON d.dept_id = u.dept_id WHERE u.id_code = ?", id);
        if (rows.isEmpty() || password == null
                || !encoder.matches(password, (String) rows.get(0).get("password_hash"))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid ID or password");
        }
        Map<String, Object> user = new HashMap<>(rows.get(0));
        user.remove("password_hash");
        return user;
    }

    public void requestPasswordOtp(String rawId, String rawEmail) {
        String id = clean(rawId);
        String email = rawEmail == null ? "" : rawEmail.trim();
        if (id.isEmpty() || email.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "College ID and email are required");
        }
        List<Map<String, Object>> users = db.queryForList(
                "SELECT user_id, full_name, email FROM users WHERE id_code = ? AND LOWER(email) = LOWER(?)",
                id, email);
        if (users.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "No account found with this College ID and email");
        }

        int userId = ((Number) users.get(0).get("user_id")).intValue();
        String fullName = String.valueOf(users.get(0).get("full_name"));
        String otp = String.valueOf(100000 + random.nextInt(900000));

        db.update("UPDATE password_reset_otps SET used = TRUE WHERE user_id = ? AND used = FALSE", userId);
        db.update(
                "INSERT INTO password_reset_otps (user_id, otp_hash, expires_at) " +
                        "VALUES (?, ?, DATE_ADD(NOW(), INTERVAL 10 MINUTE))",
                userId, encoder.encode(otp));

        SimpleMailMessage msg = new SimpleMailMessage();
        if (mailFrom != null && !mailFrom.isBlank()) {
            msg.setFrom(mailFrom);
        }
        msg.setTo(String.valueOf(users.get(0).get("email")));
        msg.setSubject("CLYVORA Password Reset Verification Code");
        msg.setText(
                "Hi " + fullName + ",\n\n" +
                        "Your CLYVORA password reset verification code is: " + otp + "\n\n" +
                        "This code expires in 10 minutes. If you did not request this, ignore this email."
        );
        mailSender.send(msg);
    }

    public void resetPasswordWithOtp(String rawId, String rawOtp, String newPassword) {
        String id = clean(rawId);
        String otp = rawOtp == null ? "" : rawOtp.trim();
        if (otp.length() != 6) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the 6-digit verification code");
        }
        if (newPassword == null || newPassword.length() < 6) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "New password must be at least 6 characters");
        }

        List<Map<String, Object>> users = db.queryForList(
                "SELECT user_id FROM users WHERE id_code = ?", id);
        if (users.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found");
        }
        int userId = ((Number) users.get(0).get("user_id")).intValue();

        List<Map<String, Object>> otps = db.queryForList(
                "SELECT otp_id, otp_hash, attempts FROM password_reset_otps " +
                        "WHERE user_id = ? AND used = FALSE AND expires_at > NOW() " +
                        "ORDER BY otp_id DESC LIMIT 1", userId);
        if (otps.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Verification code expired or not found. Request a new code.");
        }

        int otpId = ((Number) otps.get(0).get("otp_id")).intValue();
        int attempts = ((Number) otps.get(0).get("attempts")).intValue();
        String otpHash = String.valueOf(otps.get(0).get("otp_hash"));

        if (attempts >= 5) {
            db.update("UPDATE password_reset_otps SET used = TRUE WHERE otp_id = ?", otpId);
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many wrong attempts. Request a new verification code.");
        }

        if (!encoder.matches(otp, otpHash)) {
            db.update("UPDATE password_reset_otps SET attempts = attempts + 1 WHERE otp_id = ?", otpId);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid verification code");
        }

        db.update("UPDATE password_reset_otps SET used = TRUE WHERE otp_id = ?", otpId);
        db.update("UPDATE users SET password_hash = ? WHERE user_id = ?", encoder.encode(newPassword), userId);
    }
}