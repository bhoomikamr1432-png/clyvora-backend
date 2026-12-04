package com.clyvora.backend.controller;

import java.util.*;
import org.springframework.web.bind.annotation.*;
import com.clyvora.backend.service.NoticeService;

@RestController
@RequestMapping("/api/notices")
public class NoticeController {

    private final NoticeService notices;

    public NoticeController(NoticeService notices) {
        this.notices = notices;
    }

    @GetMapping
    public List<Map<String, Object>> list(@RequestParam("userId") int userId) {
        return notices.list(userId);
    }

    @PostMapping
    public Map<String, Object> create(@RequestBody Map<String, String> b) {
        notices.create(b);
        return Map.of("message", "Notice posted");
    }
}                                   