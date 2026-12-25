-- ===================== White-label site settings (single row, id = 1) =====================
CREATE TABLE site_settings (
    id BIGINT NOT NULL,
    site_name VARCHAR(100) NOT NULL,
    tagline VARCHAR(150),
    logo_key VARCHAR(500),
    primary_color VARCHAR(7) NOT NULL,
    accent_color VARCHAR(7) NOT NULL,
    support_email VARCHAR(150),
    support_phone VARCHAR(50),
    address VARCHAR(300),
    footer_text VARCHAR(300),
    public_url VARCHAR(300),
    mail_enabled BIT(1) NOT NULL DEFAULT 0,
    smtp_host VARCHAR(200),
    smtp_port INT,
    smtp_username VARCHAR(200),
    smtp_password_enc VARCHAR(1000),
    smtp_security VARCHAR(10) NOT NULL DEFAULT 'STARTTLS',   -- STARTTLS, SSL, NONE
    mail_from_address VARCHAR(200),
    mail_from_name VARCHAR(100),
    mail_test_recipient VARCHAR(200),                       -- when set, every email goes here instead
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_site_settings PRIMARY KEY (id)
);
INSERT INTO site_settings (id, site_name, tagline, primary_color, accent_color, updated_at)
VALUES (1, 'Zivara', 'Learn. Grow. Know.', '#5b4cf0', '#0ea5e9', NOW(6));

-- ===================== Email =====================
ALTER TABLE users ADD COLUMN email_notifications BIT(1) NOT NULL DEFAULT 1;

CREATE TABLE password_reset_tokens (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    purpose VARCHAR(20) NOT NULL,              -- RESET, WELCOME
    expires_at DATETIME(6) NOT NULL,
    used_at DATETIME(6),
    requested_ip VARCHAR(64),
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_password_reset_tokens PRIMARY KEY (id),
    CONSTRAINT uk_password_reset_tokens_hash UNIQUE (token_hash),
    CONSTRAINT fk_password_reset_tokens_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX idx_password_reset_tokens_user ON password_reset_tokens (user_id, created_at);

CREATE TABLE email_log (
    id BIGINT NOT NULL AUTO_INCREMENT,
    to_address VARCHAR(200) NOT NULL,
    original_to VARCHAR(200),                  -- set when redirected to the test recipient
    subject VARCHAR(300) NOT NULL,
    template VARCHAR(40) NOT NULL,
    status VARCHAR(20) NOT NULL,               -- SENT, FAILED, SKIPPED
    error VARCHAR(1000),
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_email_log PRIMARY KEY (id)
);
CREATE INDEX idx_email_log_created ON email_log (created_at);

-- ===================== Permission & menu =====================
INSERT INTO permissions (name, display_name, module) VALUES ('settings.manage', 'Manage branding & email settings', 'Administration');
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.name = 'settings.manage' WHERE r.name = 'ADMIN';

INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, 'Branding & email', 'admin/branding', 'palette', 'Name, logo, colours and email (SMTP)', 'settings.manage', 21, 1
FROM section_modules s WHERE s.name = 'Administration';

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname = 'admin/branding' WHERE r.name = 'ADMIN';
