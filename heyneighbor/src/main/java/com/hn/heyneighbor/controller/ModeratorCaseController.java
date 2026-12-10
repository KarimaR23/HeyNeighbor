package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.ModeratorCaseListRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;

/**
 * Community Moderator: the case list.
 *   GET /moderator/cases?view=all|escalated|sanctions&q=...
 * Sits under /moderator, so AccessRules already requires report.view_listing.
 * Each case links back to its report, where the decision was made.
 */
@Controller
public class ModeratorCaseController {

    private static final List<String> VIEWS = List.of("all", "escalated", "sanctions");
    private static final Map<String, String> TITLES = Map.of(
            "all", "Moderation Cases",
            "escalated", "Escalations",
            "sanctions", "Warnings and Restrictions");

    private final ModeratorCaseListRepository cases;

    public ModeratorCaseController(ModeratorCaseListRepository cases) {
        this.cases = cases;
    }

    @GetMapping("/moderator/cases")
    public String page(@RequestParam(name = "view", required = false) String view,
                       @RequestParam(name = "q", required = false) String q,
                       Model model) {
        String current = Options.oneOf(view, VIEWS);
        if (current == null) {
            current = "all";
        }
        String search = Options.text(q);
        List<Map<String, Object>> rows = cases.cases(current, search);

        model.addAttribute("pageTitle", TITLES.get(current));
        model.addAttribute("view", current);
        model.addAttribute("q", search == null ? "" : search);
        model.addAttribute("rows", rows);
        model.addAttribute("restrictions", "sanctions".equals(current) ? cases.restrictions() : List.of());
        return "ModeratorCases";
    }
}