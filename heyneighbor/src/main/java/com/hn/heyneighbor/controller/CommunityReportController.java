package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.CommunityReportRepository;
import com.hn.heyneighbor.repository.ExchangeRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import com.hn.heyneighbor.service.CommunityReportService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Community User: Report Problem. /community/report (and /community/reports) need report.create.
 * Report links on listings, profiles, messages, reviews and exchanges open this form with the item filled in.
 */
@Controller
public class CommunityReportController {

    private final CommunityReportService service;
    private final CommunityReportRepository reports;
    private final ExchangeRepository exchanges;

    public CommunityReportController(CommunityReportService service, CommunityReportRepository reports,
                                     ExchangeRepository exchanges) {
        this.service = service;
        this.reports = reports;
        this.exchanges = exchanges;
    }

    /** With type and id: the report form for that item. Without: how to report, recent exchanges and my reports. */
    @GetMapping("/community/report")
    public String form(@RequestParam(name = "type", required = false) String type,
                       @RequestParam(name = "id", required = false) Long id,
                       @RequestParam(name = "msg", required = false) Integer messageNumber,
                       HttpServletRequest request, Model model, RedirectAttributes redirect) {
        SessionUser user = user(request);
        var target = service.target(user.userId(), type, id, messageNumber);
        if (type != null && target.isEmpty()) {
            redirect.addFlashAttribute("problems", List.of("That item can't be reported from your account."));
            return "redirect:/community/report";
        }
        return render(user, target.orElse(null), Map.of("reason", "", "description", ""), null, model);
    }

    @PostMapping("/community/report")
    public String submit(@RequestParam(name = "type", required = false) String type,
                         @RequestParam(name = "id", required = false) Long id,
                         @RequestParam(name = "msg", required = false) Integer messageNumber,
                         @RequestParam(name = "reason", required = false) String reason,
                         @RequestParam(name = "description", required = false) String description,
                         HttpServletRequest request, Model model, RedirectAttributes redirect) {
        SessionUser user = user(request);
        var target = service.target(user.userId(), type, id, messageNumber);
        if (target.isEmpty()) {
            redirect.addFlashAttribute("problems", List.of("That item can't be reported from your account."));
            return "redirect:/community/report";
        }
        var result = service.submit(user.userId(), target.get(), Options.oneOf(reason, CommunityReportService.REASONS),
                Options.text(description));
        if (result.ok()) {
            redirect.addFlashAttribute("notice", "exchange".equals(type)
                    ? "Thanks. A Support Coordinator will look into this exchange and follow up."
                    : "Thanks. A Community Moderator will review your report.");
            return "redirect:/community/reports";
        }
        return render(user, target.get(), Map.of("reason", reason == null ? "" : reason,
                "description", description == null ? "" : description), result.errors(), model);
    }

    @GetMapping("/community/reports")
    public String mine(HttpServletRequest request, Model model) {
        return render(user(request), null, Map.of("reason", "", "description", ""), null, model);
    }

    private String render(SessionUser user, CommunityReportService.Target target, Map<String, String> form,
                          List<String> errors, Model model) {
        model.addAttribute("pageTitle", "Report a Problem");
        model.addAttribute("active", "/community/report");
        model.addAttribute("target", target);
        model.addAttribute("form", form);
        model.addAttribute("errors", errors);
        model.addAttribute("reasons", CommunityReportService.REASONS);
        model.addAttribute("myReports", reports.reportsBy(user.userId()));
        model.addAttribute("recentExchanges", exchanges.exchangesFor(user.userId()).stream().limit(8).toList());
        return "CommunityReport";
    }

    private static SessionUser user(HttpServletRequest request) {
        return Objects.requireNonNull(CurrentUser.get(request));
    }
}
