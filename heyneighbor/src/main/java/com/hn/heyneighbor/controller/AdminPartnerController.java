package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.PartnerAdminRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import com.hn.heyneighbor.service.PartnerAdminService;
import com.hn.heyneighbor.service.PartnerAdminService.Result;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Administrator: Manage Community Partner Accounts. All paths need organization. Approve (AccessRules).
 *   GET  /admin/partners              organizations (pending first)
 *   GET  /admin/partners/{id}         one registration with its actions
 *   POST /admin/partners/{id}/status  approve, reject, deactivate or reactivate
 */
@Controller
public class AdminPartnerController {

    private static final List<String> STATUSES = List.of("pending", "approved", "rejected", "deactivated");

    private final PartnerAdminRepository partners;
    private final PartnerAdminService service;

    public AdminPartnerController(PartnerAdminRepository partners, PartnerAdminService service) {
        this.partners = partners;
        this.service = service;
    }

    @GetMapping("/admin/partners")
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       Model model) {
        String query = Options.text(q);
        String statusFilter = Options.oneOf(status, STATUSES);
        model.addAttribute("pageTitle", "Community Partners");
        model.addAttribute("rows", partners.search(query, statusFilter));
        model.addAttribute("counts", partners.counts());
        model.addAttribute("statuses", STATUSES);
        model.addAttribute("q", query == null ? "" : query);
        model.addAttribute("status", statusFilter);
        return "AdminPartners";
    }

    @GetMapping("/admin/partners/{id}")
    public String detail(@PathVariable long id, RedirectAttributes redirect, Model model) {
        Optional<Map<String, Object>> org = partners.find(id);
        if (org.isEmpty()) {
            redirect.addFlashAttribute("error", "That organization does not exist.");
            return "redirect:/admin/partners";
        }
        model.addAttribute("pageTitle", "Review partner");
        model.addAttribute("org", org.get());
        return "AdminPartnerDetail";
    }

    @PostMapping("/admin/partners/{id}/status")
    public String change(@PathVariable long id,
                         @RequestParam(name = "action", required = false) String action,
                         @RequestParam(name = "reason", required = false) String reason,
                         HttpServletRequest request, RedirectAttributes redirect) {
        SessionUser me = CurrentUser.get(request);
        if (me == null) {
            return "redirect:/login";
        }
        Result result = service.change(me.userId(), id, Options.text(action), Options.text(reason));
        redirect.addFlashAttribute(result.ok() ? "message" : "error", result.message());
        return "redirect:/admin/partners/" + id;
    }
}
