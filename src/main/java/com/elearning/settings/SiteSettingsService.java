package com.elearning.settings;

import com.elearning.common.util.TransactionUtils;
import com.elearning.integration.core.SecretBox;
import com.elearning.storage.FileKind;
import com.elearning.storage.StorageService;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.awt.Color;

/**
 * The white-label settings (name, logo, colours, contacts, public URL) and SMTP configuration.
 * Read often (every page load, every email), so a snapshot is cached and replaced on save.
 */
@Service
@RequiredArgsConstructor
public class SiteSettingsService {
    private static final String HEX = "^#[0-9a-fA-F]{6}$";

    private final SiteSettingsRepository repository;
    private final StorageService storage;
    private final SecretBox secrets;

    @Value("${app.public-url:http://localhost:4300}")
    private String defaultPublicUrl;

    /** Immutable copy used by the rest of the app. */
    public record Snapshot(String siteName, String tagline, String logoUrl, String primaryColor, String accentColor, String supportEmail,
                           String supportPhone, String address, String footerText, String publicUrl, boolean mailEnabled, String smtpHost,
                           Integer smtpPort, String smtpUsername, String smtpPassword, SiteSettings.SmtpSecurity smtpSecurity,
                           String mailFromAddress, String mailFromName, String mailTestRecipient, String logoKey) {
        public Color primaryAwt() { return Color.decode(primaryColor); }

        public String link(String path) {
            if (path == null || path.isBlank()) return publicUrl;
            return publicUrl + (path.startsWith("/") ? path : "/" + path);
        }
    }

    /** What every visitor's browser needs (no secrets). */
    public record Branding(String siteName, String tagline, String logoUrl, String primaryColor, String accentColor, String supportEmail,
                           String supportPhone, String address, String footerText, String publicUrl) {
    }

    /** Admin view: SMTP password is never returned, only whether one is saved. */
    public record AdminSettings(Branding branding, boolean mailEnabled, String smtpHost, Integer smtpPort, String smtpUsername,
                                boolean smtpPasswordSet, SiteSettings.SmtpSecurity smtpSecurity, String mailFromAddress, String mailFromName,
                                String mailTestRecipient) {
    }

    public record SettingsRequest(
            @NotBlank @Size(max = 100) String siteName,
            @Size(max = 150) String tagline,
            @NotBlank @Pattern(regexp = HEX, message = "Use a colour like #5b4cf0") String primaryColor,
            @NotBlank @Pattern(regexp = HEX, message = "Use a colour like #0ea5e9") String accentColor,
            @Email @Size(max = 150) String supportEmail,
            @Size(max = 50) String supportPhone,
            @Size(max = 300) String address,
            @Size(max = 300) String footerText,
            @Size(max = 300) @Pattern(regexp = "^$|^https?://.+", message = "Public URL must start with http:// or https://") String publicUrl,
            Boolean mailEnabled,
            @Size(max = 200) String smtpHost,
            @Min(1) @Max(65535) Integer smtpPort,
            @Size(max = 200) String smtpUsername,
            /** null = keep the saved password, "" = remove it */ String smtpPassword,
            SiteSettings.SmtpSecurity smtpSecurity,
            @Email @Size(max = 200) String mailFromAddress,
            @Size(max = 100) String mailFromName,
            @Email @Size(max = 200) String mailTestRecipient) {
    }

    /** One snapshot per school (tenant code). */
    private final java.util.Map<String, Snapshot> cache = new java.util.concurrent.ConcurrentHashMap<>();

    /** Drops the current school's cached settings (e.g. after its storage changed, so the logo URL is rebuilt). */
    public void evict() {
        cache.remove(com.elearning.tenant.TenantContext.code());
    }

    public Snapshot get() {
        String code = com.elearning.tenant.TenantContext.code();
        Snapshot s = cache.get(code);
        if (s == null) { s = load(); cache.put(code, s); }
        return s;
    }

    public Branding branding() {
        Snapshot s = get();
        return new Branding(s.siteName(), s.tagline(), s.logoUrl(), s.primaryColor(), s.accentColor(), s.supportEmail(), s.supportPhone(),
                s.address(), s.footerText(), s.publicUrl());
    }

    public AdminSettings admin() {
        Snapshot s = get();
        return new AdminSettings(branding(), s.mailEnabled(), s.smtpHost(), s.smtpPort(), s.smtpUsername(), s.smtpPassword() != null,
                s.smtpSecurity(), s.mailFromAddress(), s.mailFromName(), s.mailTestRecipient());
    }

    @Transactional
    public AdminSettings update(SettingsRequest r) {
        SiteSettings e = entity();
        e.setSiteName(r.siteName().trim());
        e.setTagline(blank(r.tagline()));
        e.setPrimaryColor(r.primaryColor().toLowerCase());
        e.setAccentColor(r.accentColor().toLowerCase());
        e.setSupportEmail(blank(r.supportEmail()));
        e.setSupportPhone(blank(r.supportPhone()));
        e.setAddress(blank(r.address()));
        e.setFooterText(blank(r.footerText()));
        e.setPublicUrl(r.publicUrl() == null || r.publicUrl().isBlank() ? null : r.publicUrl().trim().replaceAll("/+$", ""));
        e.setSmtpHost(blank(r.smtpHost()));
        e.setSmtpPort(r.smtpPort());
        e.setSmtpUsername(blank(r.smtpUsername()));
        if (r.smtpPassword() != null) e.setSmtpPasswordEnc(r.smtpPassword().isEmpty() ? null : secrets.encrypt(r.smtpPassword()));
        e.setSmtpSecurity(r.smtpSecurity() == null ? SiteSettings.SmtpSecurity.STARTTLS : r.smtpSecurity());
        e.setMailFromAddress(blank(r.mailFromAddress()));
        e.setMailFromName(blank(r.mailFromName()));
        e.setMailTestRecipient(blank(r.mailTestRecipient()));
        boolean enable = Boolean.TRUE.equals(r.mailEnabled());
        if (enable && (e.getSmtpHost() == null || e.getMailFromAddress() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "To switch email on, fill in the SMTP server and the “From” address");
        }
        e.setMailEnabled(enable);
        TransactionUtils.afterCommit(() -> cache.remove(com.elearning.tenant.TenantContext.code()));
        cache.remove(com.elearning.tenant.TenantContext.code());
        return adminOf(toSnapshot(e));
    }

    @Transactional
    public Branding uploadLogo(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose an image");
        if (file.getSize() > 2 * 1024 * 1024) throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "Logo must be 2 MB or smaller");
        SiteSettings e = entity();
        String old = e.getLogoKey();
        e.setLogoKey(storage.store("branding", file, FileKind.IMAGE));
        TransactionUtils.afterCommit(() -> { cache.remove(com.elearning.tenant.TenantContext.code()); storage.delete(old); });
        cache.remove(com.elearning.tenant.TenantContext.code());
        return brandingOf(toSnapshot(e));
    }

    @Transactional
    public Branding removeLogo() {
        SiteSettings e = entity();
        String old = e.getLogoKey();
        e.setLogoKey(null);
        TransactionUtils.afterCommit(() -> { cache.remove(com.elearning.tenant.TenantContext.code()); storage.delete(old); });
        cache.remove(com.elearning.tenant.TenantContext.code());
        return brandingOf(toSnapshot(e));
    }

    /** Raw bytes of the logo for PDFs (null when none / unreadable / not PNG-JPEG). */
    public byte[] logoBytes() {
        String key = get().logoKey();
        if (key == null || !(key.endsWith(".png") || key.endsWith(".jpg"))) return null;
        try (var in = storage.open(key)) {
            return in.readAllBytes();
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- helpers ----------

    private SiteSettings entity() {
        return repository.findById(1L).orElseGet(() -> {
            SiteSettings s = new SiteSettings();
            s.setId(1L);
            s.setSiteName("Zivara");
            s.setTagline("Learn. Grow. Know.");
            s.setPrimaryColor("#5b4cf0");
            s.setAccentColor("#0ea5e9");
            return repository.save(s);
        });
    }

    private Snapshot load() {
        return toSnapshot(repository.findById(1L).orElseGet(() -> {
            SiteSettings s = new SiteSettings();
            s.setSiteName("Zivara");
            s.setTagline("Learn. Grow. Know.");
            s.setPrimaryColor("#5b4cf0");
            s.setAccentColor("#0ea5e9");
            return s;
        }));
    }

    private Snapshot toSnapshot(SiteSettings e) {
        String password = null;
        try { password = secrets.decrypt(e.getSmtpPasswordEnc()); } catch (RuntimeException ignored) { }
        String publicUrl = e.getPublicUrl() != null ? e.getPublicUrl() : com.elearning.tenant.TenantUrls.defaultPublicUrl(defaultPublicUrl);
        return new Snapshot(e.getSiteName(), e.getTagline(), e.getLogoKey() == null ? null : storage.publicUrl(e.getLogoKey()),
                e.getPrimaryColor(), e.getAccentColor(), e.getSupportEmail(), e.getSupportPhone(), e.getAddress(), e.getFooterText(),
                publicUrl, e.isMailEnabled(), e.getSmtpHost(), e.getSmtpPort(), e.getSmtpUsername(), password, e.getSmtpSecurity(),
                e.getMailFromAddress(), e.getMailFromName(), e.getMailTestRecipient(), e.getLogoKey());
    }

    private static Branding brandingOf(Snapshot s) {
        return new Branding(s.siteName(), s.tagline(), s.logoUrl(), s.primaryColor(), s.accentColor(), s.supportEmail(), s.supportPhone(),
                s.address(), s.footerText(), s.publicUrl());
    }

    private static AdminSettings adminOf(Snapshot s) {
        return new AdminSettings(brandingOf(s), s.mailEnabled(), s.smtpHost(), s.smtpPort(), s.smtpUsername(), s.smtpPassword() != null,
                s.smtpSecurity(), s.mailFromAddress(), s.mailFromName(), s.mailTestRecipient());
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
