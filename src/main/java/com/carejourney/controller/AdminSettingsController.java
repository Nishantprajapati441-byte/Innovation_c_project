package com.carejourney.controller;

import com.carejourney.entity.AdminUser;
import com.carejourney.entity.SiteSetting;
import com.carejourney.repository.AdminUserRepository;
import com.carejourney.repository.SiteSettingRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Handles admin password changes (BCrypt) and public contact / WhatsApp settings.
 */
@Controller
@RequestMapping("/admin/settings")
public class AdminSettingsController {

    private final AdminUserRepository adminUserRepository;
    private final SiteSettingRepository siteSettingRepository;
    private final PasswordEncoder passwordEncoder;

    public AdminSettingsController(
            AdminUserRepository adminUserRepository,
            SiteSettingRepository siteSettingRepository,
            PasswordEncoder passwordEncoder) {
        this.adminUserRepository = adminUserRepository;
        this.siteSettingRepository = siteSettingRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @GetMapping
    public String settingsPage(Model model) {
        SiteSetting setting = siteSettingRepository.findById(1L).orElseGet(SiteSetting::new);
        model.addAttribute("setting", setting);
        return "admin/settings";
    }

    @PostMapping("/password")
    public String changePassword(
            @RequestParam String currentPassword,
            @RequestParam String newPassword,
            @RequestParam String confirmPassword,
            Authentication authentication,
            RedirectAttributes redirectAttributes) {

        AdminUser admin = adminUserRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new IllegalStateException("Authenticated admin not found"));

        if (!passwordEncoder.matches(currentPassword, admin.getPasswordHash())) {
            redirectAttributes.addFlashAttribute("passwordError", "Current password is incorrect.");
            return "redirect:/admin/settings";
        }
        if (newPassword == null || newPassword.length() < 8) {
            redirectAttributes.addFlashAttribute("passwordError", "New password must be at least 8 characters.");
            return "redirect:/admin/settings";
        }
        if (!newPassword.equals(confirmPassword)) {
            redirectAttributes.addFlashAttribute("passwordError", "New password and confirmation do not match.");
            return "redirect:/admin/settings";
        }

        admin.setPasswordHash(passwordEncoder.encode(newPassword));
        adminUserRepository.save(admin);
        redirectAttributes.addFlashAttribute("passwordSuccess", "Password updated successfully.");
        return "redirect:/admin/settings";
    }

    @PostMapping("/contact")
    public String updateContact(
            @RequestParam String whatsappNumber,
            @RequestParam String supportEmail,
            @RequestParam(required = false) String supportPhone,
            @RequestParam(required = false) String officeAddress,
            RedirectAttributes redirectAttributes) {

        String cleanWhatsapp = whatsappNumber != null ? whatsappNumber.trim() : "";
        String cleanEmail = supportEmail != null ? supportEmail.trim() : "";
        if (cleanWhatsapp.isBlank() || cleanWhatsapp.length() > 40) {
            redirectAttributes.addFlashAttribute("contactError", "Please provide a valid WhatsApp number (max 40 characters).");
            return "redirect:/admin/settings";
        }
        if (cleanEmail.isBlank() || cleanEmail.length() > 160 || !cleanEmail.contains("@")) {
            redirectAttributes.addFlashAttribute("contactError", "Please provide a valid support email address.");
            return "redirect:/admin/settings";
        }

        SiteSetting setting = siteSettingRepository.findById(1L).orElseGet(SiteSetting::new);
        setting.setId(1L);
        setting.setWhatsappNumber(cleanWhatsapp);
        setting.setSupportEmail(cleanEmail);
        setting.setSupportPhone(supportPhone != null && !supportPhone.isBlank() ? supportPhone.trim() : null);
        setting.setOfficeAddress(officeAddress != null && !officeAddress.isBlank() ? officeAddress.trim() : null);
        siteSettingRepository.save(setting);

        redirectAttributes.addFlashAttribute("contactSuccess", "Contact details updated.");
        return "redirect:/admin/settings";
    }
}
