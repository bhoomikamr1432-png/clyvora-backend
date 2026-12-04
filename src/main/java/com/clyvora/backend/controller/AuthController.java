package com.clyvora.backend.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import com.clyvora.backend.service.AuthService;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/check-id")
    public Map<String, Object> checkId(@RequestBody Map<String, String> b) {
        return auth.checkId(b.get("idCode"));
    }

    @PostMapping("/set-password")
    public Map<String, Object> setPassword(@RequestBody Map<String, String> b) {
        auth.setPassword(
                b.get("idCode"),
                b.get("fullName"),
                b.get("email"),
                b.get("phone"),
                b.get("semester"),
                b.get("section"),
                b.get("password")
        );
        return Map.of("message", "Account created");
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Map<String, String> b) {
        return auth.login(b.get("idCode"), b.get("password"));
    }

    @PostMapping("/forgot-password/request-otp")
    public Map<String, Object> requestOtp(@RequestBody Map<String, String> b) {
        auth.requestPasswordOtp(b.get("idCode"), b.get("email"));
        return Map.of("message", "OTP sent to email");
    }

    @PostMapping("/forgot-password/reset")
    public Map<String, Object> resetPassword(@RequestBody Map<String, String> b) {
        auth.resetPasswordWithOtp(b.get("idCode"), b.get("otp"), b.get("newPassword"));
        return Map.of("message", "Password reset successful");
    }
}