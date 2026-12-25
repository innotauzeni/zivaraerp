package com.elearning.settings;

import com.elearning.mail.EmailLog;
import com.elearning.mail.EmailTemplates;
import com.elearning.mail.MailService;
import com.elearning.settings.SiteSettingsService.AdminSettings;
import com.elearning.settings.SiteSettingsService.Branding;
import com.elearning.settings.SiteSettingsService.SettingsRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.concurrent.TimeUnit;

@RestController
@RequiredArgsConstructor
public class SettingsController {
    private final SiteSettingsService settings;
    private final MailService mail;

    public record TestEmailRequest(@NotBlank @Email String to) {
    }

    /** Public: name, logo, colours and contacts for every page (white-label). */
    @GetMapping("/site/branding")
    public ResponseEntity<Branding> branding() {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(60, TimeUnit.SECONDS).cachePublic()).body(settings.branding());
    }

    @GetMapping("/admin/settings")
    @PreAuthorize("hasAuthority('settings.manage')")
    public AdminSettings get() { return settings.admin(); }

    @PutMapping("/admin/settings")
    @PreAuthorize("hasAuthority('settings.manage')")
    public AdminSettings update(@Valid @RequestBody SettingsRequest r) { return settings.update(r); }

    @PostMapping(value = "/admin/settings/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('settings.manage')")
    public Branding uploadLogo(@RequestPart("file") MultipartFile file) { return settings.uploadLogo(file); }

    @DeleteMapping("/admin/settings/logo")
    @PreAuthorize("hasAuthority('settings.manage')")
    public Branding removeLogo() { return settings.removeLogo(); }

    /** Sends a sample branded email right away and reports the SMTP result. */
    @PostMapping("/admin/settings/test-email")
    @PreAuthorize("hasAuthority('settings.manage')")
    public MailService.SendResult testEmail(@Valid @RequestBody TestEmailRequest r) {
        var s = settings.get();
        return mail.deliver(r.to().trim(), "test", new EmailTemplates.Content("Your email is working 🎉",
                List.of("This is a test email from " + s.siteName() + ".",
                        "If you can read this, your SMTP settings are correct and learners will receive password resets, receipts, invitations and course updates."),
                "Open " + s.siteName(), s.publicUrl(), "Sent from Branding & email → Send test email."));
    }

    @GetMapping("/admin/settings/email-log")
    @PreAuthorize("hasAuthority('settings.manage')")
    public Page<MailService.LogEntry> emailLog(@RequestParam(required = false) EmailLog.Status status, @RequestParam(required = false) String q,
                                               @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return mail.log(status, q, page, size);
    }
}
