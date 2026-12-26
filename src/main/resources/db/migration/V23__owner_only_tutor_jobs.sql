-- ===================== The system owner runs the platform; administrators run an institution =====================
-- Coins, platform revenue, school plans/invoices and sign-in-as belong to the owner only.
DELETE rp FROM role_permissions rp JOIN roles r ON r.id = rp.role_id JOIN permissions p ON p.id = rp.permission_id
WHERE r.name <> 'SYSTEM_OWNER' AND p.name IN ('coins.manage', 'platform.manage', 'users.impersonate', 'system.owner');

DELETE rm FROM role_menus rm JOIN roles r ON r.id = rm.role_id JOIN system_modules m ON m.id = rm.system_module_id
WHERE r.name <> 'SYSTEM_OWNER' AND m.access_name IN ('coins.manage', 'platform.manage', 'users.impersonate', 'system.owner');

-- ===================== "Name your price" tutoring (open requests that tutors bid on) =====================
ALTER TABLE coin_settings
    ADD COLUMN job_commission_percent INT NOT NULL DEFAULT 10,
    ADD COLUMN job_commission_min_coins INT NOT NULL DEFAULT 10;

CREATE TABLE tutor_jobs (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    student_id       BIGINT        NOT NULL,
    name             VARCHAR(100)  NOT NULL,
    phone            VARCHAR(30)   NOT NULL,
    subject          VARCHAR(120)  NOT NULL,
    class_level      VARCHAR(20)   NULL,
    details          VARCHAR(2000) NOT NULL,
    mode             VARCHAR(20)   NOT NULL DEFAULT 'BOTH',
    location         VARCHAR(120)  NULL,
    offered_price    DECIMAL(12,2) NOT NULL,
    currency         VARCHAR(3)    NOT NULL DEFAULT 'USD',
    lessons_per_week INT           NULL,
    status           VARCHAR(20)   NOT NULL DEFAULT 'OPEN',
    accepted_offer_id BIGINT       NULL,
    commission_coins INT           NULL,
    created_at       DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    expires_at       DATETIME(6)   NOT NULL,
    decided_at       DATETIME(6)   NULL,
    CONSTRAINT fk_tjob_student FOREIGN KEY (student_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_tjob_open (status, expires_at),
    INDEX idx_tjob_student (student_id, status)
);

CREATE TABLE tutor_offers (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    job_id      BIGINT        NOT NULL,
    tutor_id    BIGINT        NOT NULL,
    price       DECIMAL(12,2) NOT NULL,
    message     VARCHAR(500)  NULL,
    status      VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    created_at  DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at  DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_toffer_job FOREIGN KEY (job_id) REFERENCES tutor_jobs (id) ON DELETE CASCADE,
    CONSTRAINT fk_toffer_tutor FOREIGN KEY (tutor_id) REFERENCES tutor_profiles (user_id) ON DELETE CASCADE,
    UNIQUE KEY uq_toffer (job_id, tutor_id),
    INDEX idx_toffer_tutor (tutor_id, status)
);
