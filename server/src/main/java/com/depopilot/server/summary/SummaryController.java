package com.depopilot.server.summary;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/summary")
class SummaryController {

    private final DailySummaryService summaries;

    SummaryController(DailySummaryService summaries) {
        this.summaries = summaries;
    }

    @GetMapping("/daily")
    DailySummary daily() {
        return summaries.today();
    }
}
