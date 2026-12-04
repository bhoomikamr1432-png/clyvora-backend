package com.clyvora.backend.controller;

import java.util.*;
import org.springframework.web.bind.annotation.*;
import com.clyvora.backend.service.EventService;

@RestController
@RequestMapping("/api/events")
public class EventController {
        @GetMapping("/manage")
    public List<Map<String, Object>> manage(@RequestParam("userId") int userId) {
        return events.manage(userId);
    }

    @GetMapping("/{id}/roster")
    public List<Map<String, Object>> roster(@PathVariable("id") int id, @RequestParam("userId") int userId) {
        return events.roster(id, userId);
    }

    @PostMapping("/{id}/manage")
    public Map<String, Object> manageAction(@PathVariable("id") int id, @RequestBody Map<String, String> b) {
        events.manageAction(id, Integer.parseInt(b.get("userId")), b.get("action"));
        return Map.of("message", "Done");
    }

    @PostMapping("/{id}/attendance")
    public Map<String, Object> attendance(@PathVariable("id") int id, @RequestBody Map<String, String> b) {
        events.markAttendance(id, Integer.parseInt(b.get("userId")),
            Integer.parseInt(b.get("targetUserId")), "true".equals(b.get("present")));
        return Map.of("message", "Saved");
    }

    private final EventService events;

    public EventController(EventService events) {
        this.events = events;
    }

    @GetMapping
    public List<Map<String, Object>> list(@RequestParam("userId") int userId,
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "category", required = false) String category,
            @RequestParam(value = "deptId", required = false) String deptId,
            @RequestParam(value = "date", required = false) String date) {
        return events.list(userId, q, category, deptId, date);
    }

    @GetMapping("/my")
    public List<Map<String, Object>> my(@RequestParam("userId") int userId) {
        return events.my(userId);
    }

    @GetMapping("/pending")
    public List<Map<String, Object>> pending(@RequestParam("userId") int userId) {
        return events.pending(userId);
    }

    @GetMapping("/{id}/pass")
    public Map<String, Object> pass(@PathVariable("id") int id, @RequestParam("userId") int userId) {
        return events.pass(id, userId);
    }

    @PostMapping
    public Map<String, Object> create(@RequestBody Map<String, String> b) {
        events.create(b);
        return Map.of("message", "Event saved");
    }

    @PostMapping("/{id}/approve")
    public Map<String, Object> approve(@PathVariable("id") int id, @RequestBody Map<String, String> b) {
        events.approve(id, Integer.parseInt(b.get("userId")));
        return Map.of("message", "Event approved");
    }

    @PostMapping("/{id}/register")
    public Map<String, Object> register(@PathVariable("id") int id, @RequestBody Map<String, String> b) {
        boolean force = "true".equals(b.get("force"));
        return Map.of("status", events.register(id, Integer.parseInt(b.get("userId")), force));
    }

    @PostMapping("/{id}/cancel")
    public Map<String, Object> cancel(@PathVariable("id") int id, @RequestBody Map<String, String> b) {
        events.cancel(id, Integer.parseInt(b.get("userId")));
        return Map.of("message", "Registration cancelled");
    }

    @PostMapping("/checkin")
    public Map<String, Object> checkIn(@RequestBody Map<String, String> b) {
        return events.checkIn(Integer.parseInt(b.get("userId")), b.get("passCode"));
    }
}