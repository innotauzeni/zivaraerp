package com.elearning.settings;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** White-label branding and outgoing-email settings. Exactly one row (id = 1). */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "site_settings")
public class SiteSettings {
    public enum SmtpSecurity { STARTTLS, SSL, NONE }

    @Id
    private Long id;

    @Column(name = "site_name", nullable = false, length = 100)
    private String siteName;

    @Column(length = 150)
    private String tagline;

    @Column(name = "logo_key", length = 500)
    private String logoKey;

    @Column(name = "primary_color", nullable = false, length = 7)
    private String primaryColor;

    @Column(name = "accent_color", nullable = false, length = 7)
    private String accentColor;

    @Column(name = "support_email", length = 150)
    private String supportEmail;

    @Column(name = "support_phone", length = 50)
    private String supportPhone;

    @Column(length = 300)
    private String address;

    @Column(name = "footer_text", length = 300)
    private String footerText;

    @Column(name = "public_url", length = 300)
    private String publicUrl;

    @Column(name = "mail_enabled", nullable = false)
    private boolean mailEnabled;

    @Column(name = "smtp_host", length = 200)
    private String smtpHost;

    @Column(name = "smtp_port")
    private Integer smtpPort;

    @Column(name = "smtp_username", length = 200)
    private String smtpUsername;

    @Column(name = "smtp_password_enc", length = 1000)
    private String smtpPasswordEnc;

    @Enumerated(EnumType.STRING)
    @Column(name = "smtp_security", nullable = false, length = 10)
    private SmtpSecurity smtpSecurity = SmtpSecurity.STARTTLS;

    @Column(name = "mail_from_address", length = 200)
    private String mailFromAddress;

    @Column(name = "mail_from_name", length = 100)
    private String mailFromName;

    @Column(name = "mail_test_recipient", length = 200)
    private String mailTestRecipient;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    @PreUpdate
    void touch() {
        updatedAt = LocalDateTime.now();
    }
}
