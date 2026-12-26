-- ===================== Tutor marketplace =====================
-- Tutors advertise; learners (or parents, even without an account) send a request; a tutor spends one
-- acceptance credit to accept it and see the learner's phone number. Credits come in packages bought with coins.
CREATE TABLE tutor_profiles (
    user_id      BIGINT PRIMARY KEY,
    headline     VARCHAR(150)  NOT NULL,
    bio          TEXT          NULL,
    subjects     VARCHAR(500)  NOT NULL,
    class_levels VARCHAR(300)  NULL,
    mode         VARCHAR(20)   NOT NULL DEFAULT 'BOTH',
    location     VARCHAR(120)  NULL,
    rate_text    VARCHAR(80)   NULL,
    experience_years INT       NULL,
    qualifications VARCHAR(500) NULL,
    active       BIT(1)        NOT NULL DEFAULT 1,
    credits      INT           NOT NULL DEFAULT 0,
    accepted_total INT         NOT NULL DEFAULT 0,
    created_at   DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at   DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_tutor_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_tutor_active (active)
);

CREATE TABLE tutor_requests (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    tutor_id      BIGINT       NOT NULL,
    student_id    BIGINT       NULL,
    name          VARCHAR(100) NOT NULL,
    phone         VARCHAR(30)  NOT NULL,
    email         VARCHAR(150) NULL,
    subject       VARCHAR(120) NOT NULL,
    class_level   VARCHAR(20)  NULL,
    reason        VARCHAR(2000) NOT NULL,
    status        VARCHAR(20)  NOT NULL DEFAULT 'NEW',
    created_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    decided_at    DATETIME(6)  NULL,
    CONSTRAINT fk_treq_tutor FOREIGN KEY (tutor_id) REFERENCES tutor_profiles (user_id) ON DELETE CASCADE,
    CONSTRAINT fk_treq_student FOREIGN KEY (student_id) REFERENCES users (id) ON DELETE SET NULL,
    INDEX idx_treq_tutor (tutor_id, status, created_at)
);

CREATE TABLE tutor_packages (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(80)  NOT NULL,
    coins       INT          NOT NULL,
    acceptances INT          NOT NULL,
    active      BIT(1)       NOT NULL DEFAULT 1,
    sort_order  INT          NOT NULL DEFAULT 0
);
INSERT INTO tutor_packages (name, coins, acceptances, sort_order) VALUES
('Starter', 5, 10, 1), ('Busy tutor', 20, 50, 2), ('Tuition centre', 50, 150, 3);

-- ===================== Payment methods the owner configures (bank, cash, mobile money …) =====================
CREATE TABLE manual_payment_methods (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    name         VARCHAR(80)   NOT NULL,
    kind         VARCHAR(20)   NOT NULL,
    currency     VARCHAR(3)    NOT NULL DEFAULT 'USD',
    account_details VARCHAR(500) NULL,
    instructions VARCHAR(1000) NULL,
    active       BIT(1)        NOT NULL DEFAULT 1,
    sort_order   INT           NOT NULL DEFAULT 0
);
INSERT INTO manual_payment_methods (name, kind, currency, account_details, instructions, active, sort_order) VALUES
('Bank transfer (USD)', 'BANK', 'USD', 'Bank: …  Account name: …  Account number: …  Branch: …', 'Use the order reference as the payment reference, then send us the proof of payment.', 0, 1),
('Bank transfer (ZWG)', 'BANK', 'ZWG', 'Bank: …  Account name: …  Account number: …', 'Pay the ZWG amount shown (at today''s rate) and quote the order reference.', 0, 2),
('EcoCash merchant', 'MOBILE', 'USD', 'Merchant code: …  Name: …', 'Dial *151# → Pay merchant, then type the EcoCash confirmation code below.', 0, 3),
('Cash at the office', 'CASH', 'USD', 'Address and opening hours: …', 'Bring the order reference; we confirm on receipt.', 0, 4);

-- ===================== Currencies and exchange rate =====================
CREATE TABLE currency_settings (
    id            BIGINT PRIMARY KEY,
    base_currency VARCHAR(3)     NOT NULL DEFAULT 'USD',
    alt_currency  VARCHAR(3)     NOT NULL DEFAULT 'ZWG',
    rate          DECIMAL(14,4)  NOT NULL DEFAULT 26.7500,
    updated_at    DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_by    VARCHAR(100)   NULL
);
INSERT INTO currency_settings (id) VALUES (1);

CREATE TABLE exchange_rate_history (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    rate       DECIMAL(14,4) NOT NULL,
    set_by     VARCHAR(100)  NULL,
    created_at DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
);

ALTER TABLE school_invoices ADD COLUMN alt_currency VARCHAR(3) NULL;
ALTER TABLE school_invoices ADD COLUMN alt_rate DECIMAL(14,4) NULL;
ALTER TABLE school_invoices ADD COLUMN alt_amount DECIMAL(14,2) NULL;
ALTER TABLE school_invoices ADD COLUMN paid_currency VARCHAR(3) NULL;
ALTER TABLE school_invoices ADD COLUMN paid_amount DECIMAL(14,2) NULL;

ALTER TABLE orders ADD COLUMN manual_method_id BIGINT NULL;
ALTER TABLE orders ADD COLUMN pay_currency VARCHAR(3) NULL;
ALTER TABLE orders ADD COLUMN pay_amount DECIMAL(14,2) NULL;

-- ===================== Menus =====================
INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, v.name, v.slugname, v.icon, v.description, v.access_name, v.sort_order, 1
FROM section_modules s JOIN (
    SELECT 'Learning' AS section, 'Find a tutor' AS name, 'tutors' AS slugname, 'search' AS icon, 'Extra lessons from tutors near you or online' AS description, NULL AS access_name, 9 AS sort_order
    UNION ALL SELECT 'Teaching', 'My tutoring', 'tutor', 'briefcase', 'Advertise extra lessons and accept students', 'learning.view', 8
) v ON v.section = s.name;

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname IN ('tutors', 'tutor') WHERE r.name IN ('STUDENT', 'INSTRUCTOR', 'ADMIN', 'SYSTEM_OWNER', 'PARENT');
