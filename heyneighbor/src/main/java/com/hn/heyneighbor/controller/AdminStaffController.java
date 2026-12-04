package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.StaffAdminRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import com.hn.heyneighbor.service.StaffAdminService;
import com.hn.heyneighbor.service.StaffAdminService.NewStaff;
import com.hn.heyneighbor.service.StaffAdminService.Result;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Administrator: Manage Administrative Staff. All paths need staff. Manage (AccessRules).
 *   GET  /admin/staff accounts and the form for a new one
 *   POST /admin/staff    create a Moderator, Support Coordinator or Administrator account
 * Existing staff are managed on /admin/users/{id} (status and role).
 */
@Controller
public class AdminStaffController {

    private final StaffAdminRepository staff;
    private final StaffAdminService service;

    public AdminStaffController(StaffAdminRepository staff, StaffAdminService service) {
        this.staff = staff;
        this.service = service;
    }

    @GetMapping("/admin/staff")
    public String page(Model model) {
        if (!model.containsAttribute("form")) {
            Map<String, String> form = new HashMap<>();
            form.put("displayName", "");
            form.put("email", "");
            form.put("role", "moderator");
            model.addAttribute("form", form);
        }
        model.addAttribute("pageTitle", "Staff Accounts");
        model.addAttribute("rows", staff.staff());
        model.addAttribute("roles", StaffAdminService.STAFF_ROLES);
        model.addAttribute("minPassword", staff.minPasswordLength());
        return "AdminStaff";
    }

    @PostMapping("/admin/staff")
    public String create(@RequestParam(name = "displayName", required = false) String displayName,
                         @RequestParam(name = "email", required = false) String email,
                         @RequestParam(name = "role", required = false) String role,
                         @RequestParam(name = "password", required = false) String password,
                         HttpServletRequest request, RedirectAttributes redirect) {
        SessionUser me = CurrentUser.get(request);
        if (me == null) {
            return "redirect:/login";
        }
        NewStaff input = new NewStaff(Options.text(displayName), Options.text(email),
                Options.oneOf(role, StaffAdminService.STAFF_ROLES),
                password == null || password.isBlank() ? null : password);   // a password is never trimmed
        Result result = service.create(me.userId(), input);
        if (result.ok()) {
            redirect.addFlashAttribute("message", result.message());
        } else {
            redirect.addFlashAttribute("errors", result.errors());
            Map<String, String> form = new HashMap<>();
            form.put("displayName", displayName == null ? "" : displayName);
            form.put("email", email == null ? "" : email);
            form.put("role", role == null ? "moderator" : role);
            redirect.addFlashAttribute("form", form);   // the password is never sent back to the page
        }
        return "redirect:/admin/staff";
    }
}
