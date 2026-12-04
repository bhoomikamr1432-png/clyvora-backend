package com.clyvora.backend.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import com.clyvora.backend.service.StatsService;

@RestController
@RequestMapping("/api/stats")
public class StatsController {

    private final StatsService stats;

    public StatsController(StatsService stats) {
        this.stats = stats;
    }

    @GetMapping
    public Map<String, Object> get(@RequestParam("userId") int userId) {
        return stats.stats(userId);
    }
}