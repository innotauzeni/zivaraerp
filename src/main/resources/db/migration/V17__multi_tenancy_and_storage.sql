-- Many schools on one installation: each school (tenant) gets its own database on the same server.
-- The tenants table is only used in the platform (main) database; in school databases it stays empty.
CREATE TABLE tenants (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    code          VARCHAR(30)  NOT NULL,
    name          VARCHAR(150) NOT NULL,
    db_name       VARCHAR(64)  NOT NULL,
    domains       VARCHAR(1000) NULL,
    public_url    VARCHAR(300) NULL,
    status        VARCHAR(20)  NOT NULL DEFAULT 'PROVISIONING',
    max_users     INT NULL,
    max_courses   INT NULL,
    contact_name  VARCHAR(150) NULL,
    contact_email VARCHAR(150) NULL,
    notes         VARCHAR(1000) NULL,
    last_error    VARCHAR(1000) NULL,
    created_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_tenants_code UNIQUE (code),
    CONSTRAINT uk_tenants_db UNIQUE (db_name)
);

-- Where this school's files (videos, images, documents) are kept. No row / provider DEFAULT = the platform's storage.
CREATE TABLE storage_settings (
    id               BIGINT PRIMARY KEY,
    provider         VARCHAR(20)  NOT NULL DEFAULT 'DEFAULT',
    preset           VARCHAR(30)  NULL,
    bucket           VARCHAR(100) NULL,
    region           VARCHAR(50)  NULL,
    endpoint         VARCHAR(300) NULL,
    access_key       VARCHAR(200) NULL,
    secret_key_enc   VARCHAR(1000) NULL,
    public_base_url  VARCHAR(300) NULL,
    path_style       BIT(1)       NOT NULL DEFAULT 1,
    key_prefix       VARCHAR(100) NULL,
    updated_at       DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
);
INSERT INTO storage_settings (id, provider) VALUES (1, 'DEFAULT');

INSERT INTO permissions (name, display_name, module) VALUES ('platform.manage', 'Manage schools on the platform', 'Administration');
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.name = 'platform.manage' WHERE r.name = 'ADMIN';

INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, 'Schools', 'admin/schools', 'school', 'Schools and companies running on this installation', 'platform.manage', 1, 1
FROM section_modules s WHERE s.name = 'Administration';

INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, 'File storage', 'admin/storage', 'hard-drive', 'Where videos, images and documents are stored', 'settings.manage', 22, 1
FROM section_modules s WHERE s.name = 'Administration';

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname IN ('admin/schools', 'admin/storage') WHERE r.name = 'ADMIN';
