package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.RoleAdminRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import com.hn.heyneighbor.service.RoleAdminService;
import com.hn.heyneighbor.service.RoleAdminService.Result;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Administrator: Manage Roles and Permissions. Every path here needs the role.change permission.
 *   GET  /admin/roles                       roles, and the permissions of the chosen role
 *   POST /admin/roles/permissions           save the permissions of one role
 *   POST /admin/roles/assign/{userId}       move one account to another role
 */
@Controller
public class AdminRoleController {

    private final RoleAdminRepository roles;
    private final RoleAdminService roleService;

    public AdminRoleController(RoleAdminRepository roles, RoleAdminService roleService) {
        this.roles = roles;
        this.roleService = roleService;
    }

    @GetMapping("/admin/roles")
    public String page(@RequestParam(name = "role", required = false) String role, Model model) {
        String selected = Options.oneOf(role, RoleAdminService.EDITABLE);
        if (selected == null) {
            selected = RoleAdminService.EDITABLE.get(0);
        }
        Map<String, Object> chosen = roles.findRole(selected).orElseThrow();
        model.addAttribute("pageTitle", "Roles and Permissions");
        model.addAttribute("roles", roles.roles());
        model.addAttribute("editable", RoleAdminService.EDITABLE);
        model.addAttribute("selected", selected);
        model.addAttribute("chosen", chosen);
        model.addAttribute("grid", roles.permissionGrid(((Number) chosen.get("role_id")).longValue()));
        return "AdminRoles";
    }

    @PostMapping("/admin/roles/permissions")
    public String save(@RequestParam(name = "role", required = false) String role,
                       @RequestParam(name = "permission", required = false) List<Long> permission,
                       RedirectAttributes redirect) {
        String roleName = Options.oneOf(role, RoleAdminService.EDITABLE);
        if (roleName == null) {
            redirect.addFlashAttribute("error", "Choose one of the listed roles.");
            return "redirect:/admin/roles";
        }
        Set<Long> wanted = permission == null ? new HashSet<>() : new HashSet<>(permission);
        Result result = roleService.savePermissions(roleName, wanted);
        redirect.addFlashAttribute(result.ok() ? "message" : "error", result.message());
        return "redirect:/admin/roles?role=" + roleName;
    }

    @PostMapping("/admin/roles/assign/{userId}")
    public String assign(@PathVariable long userId,
                         @RequestParam(name = "role", required = false) String role,
                         HttpServletRequest request, RedirectAttributes redirect) {
        SessionUser me = CurrentUser.get(request);
        if (me == null) {
            return "redirect:/login";
        }
        Optional<Map<String, Object>> account = roles.findAccount(userId);
        if (account.isEmpty()) {
            redirect.addFlashAttribute("error", "That account does not exist.");
            return "redirect:/admin/users";
        }
        Result result = roleService.assign(me.userId(), userId, Options.text(role));
        redirect.addFlashAttribute(result.ok() ? "message" : "error", result.message());
        return "redirect:/admin/users/" + userId;
    }
}