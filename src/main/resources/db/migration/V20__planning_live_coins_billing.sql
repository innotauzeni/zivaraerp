-- ===================== Zimbabwe class levels: ECD A/B, Grade 1–7, Form 1–6 =====================
ALTER TABLE courses ADD COLUMN class_level VARCHAR(20) NULL;
ALTER TABLE courses ADD COLUMN featured_until DATETIME(6) NULL;
CREATE INDEX idx_courses_class_level ON courses (class_level);

UPDATE courses SET class_level = 'FORM_4' WHERE class_level IS NULL AND (title LIKE '%O Level%' OR title LIKE '%IGCSE%');
UPDATE courses SET class_level = 'FORM_6' WHERE class_level IS NULL AND title LIKE '%A Level%';
UPDATE courses SET class_level = 'FORM_5' WHERE class_level IS NULL AND (title LIKE '%AS &%' OR title LIKE '% AS %');

-- ===================== Detailed Lesson Plans (DLP) and Schemes of Work =====================
CREATE TABLE schemes_of_work (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    teacher_id   BIGINT       NOT NULL,
    course_id    BIGINT       NULL,
    school_name  VARCHAR(150) NULL,
    subject      VARCHAR(120) NOT NULL,
    class_level  VARCHAR(20)  NULL,
    class_name   VARCHAR(60)  NULL,
    term         INT          NOT NULL,
    year         INT          NOT NULL,
    aims         TEXT         NULL,
    created_at   DATETIME(6)  NOT NULL,
    updated_at   DATETIME(6)  NOT NULL,
    CONSTRAINT fk_schemes_teacher FOREIGN KEY (teacher_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_schemes_course FOREIGN KEY (course_id) REFERENCES courses (id) ON DELETE SET NULL
);

CREATE TABLE scheme_weeks (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    scheme_id   BIGINT       NOT NULL,
    week_no     INT          NOT NULL,
    week_ending DATE         NULL,
    topic       VARCHAR(255) NOT NULL,
    objectives  TEXT         NULL,
    competences TEXT         NULL,
    content     TEXT         NULL,
    methods     TEXT         NULL,
    media       TEXT         NULL,
    refs        TEXT         NULL,
    evaluation  TEXT         NULL,
    sort_order  INT          NOT NULL DEFAULT 0,
    CONSTRAINT fk_weeks_scheme FOREIGN KEY (scheme_id) REFERENCES schemes_of_work (id) ON DELETE CASCADE
);

CREATE TABLE lesson_plans (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    teacher_id       BIGINT       NOT NULL,
    course_id        BIGINT       NULL,
    scheme_id        BIGINT       NULL,
    scheme_week      INT          NULL,
    school_name      VARCHAR(150) NULL,
    subject          VARCHAR(120) NOT NULL,
    class_level      VARCHAR(20)  NULL,
    class_name       VARCHAR(60)  NULL,
    lesson_date      DATE         NULL,
    start_time       VARCHAR(10)  NULL,
    duration_minutes INT          NULL,
    learners_count   INT          NULL,
    topic            VARCHAR(255) NOT NULL,
    sub_topic        VARCHAR(255) NULL,
    objectives       TEXT         NULL,
    competences      TEXT         NULL,
    values_text      TEXT         NULL,
    assumed_knowledge TEXT        NULL,
    media            TEXT         NULL,
    refs             TEXT         NULL,
    methods          TEXT         NULL,
    steps_json       MEDIUMTEXT   NULL,
    assessment       TEXT         NULL,
    homework         TEXT         NULL,
    evaluation       TEXT         NULL,
    status           VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    supervisor_comment TEXT       NULL,
    checked_by       VARCHAR(100) NULL,
    checked_at       DATETIME(6)  NULL,
    created_at       DATETIME(6)  NOT NULL,
    updated_at       DATETIME(6)  NOT NULL,
    CONSTRAINT fk_plans_teacher FOREIGN KEY (teacher_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_plans_course FOREIGN KEY (course_id) REFERENCES courses (id) ON DELETE SET NULL,
    CONSTRAINT fk_plans_scheme FOREIGN KEY (scheme_id) REFERENCES schemes_of_work (id) ON DELETE SET NULL,
    INDEX idx_plans_teacher_date (teacher_id, lesson_date)
);

-- ===================== Live classes =====================
CREATE TABLE live_sessions (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    host_id       BIGINT       NOT NULL,
    course_id     BIGINT       NULL,
    title         VARCHAR(200) NOT NULL,
    description   VARCHAR(1000) NULL,
    scheduled_at  DATETIME(6)  NULL,
    duration_minutes INT       NULL,
    status        VARCHAR(20)  NOT NULL DEFAULT 'SCHEDULED',
    started_at    DATETIME(6)  NULL,
    ended_at      DATETIME(6)  NULL,
    price_coins   INT          NOT NULL DEFAULT 0,
    created_at    DATETIME(6)  NOT NULL,
    updated_at    DATETIME(6)  NOT NULL,
    CONSTRAINT fk_live_host FOREIGN KEY (host_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_live_course FOREIGN KEY (course_id) REFERENCES courses (id) ON DELETE CASCADE,
    INDEX idx_live_status (status, scheduled_at)
);

CREATE TABLE live_attendance (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    session_id  BIGINT      NOT NULL,
    user_id     BIGINT      NOT NULL,
    joined_at   DATETIME(6) NOT NULL,
    left_at     DATETIME(6) NULL,
    seconds     INT         NOT NULL DEFAULT 0,
    CONSTRAINT fk_att_session FOREIGN KEY (session_id) REFERENCES live_sessions (id) ON DELETE CASCADE,
    CONSTRAINT fk_att_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_att_session (session_id, user_id)
);

CREATE TABLE live_tickets (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    session_id  BIGINT      NOT NULL,
    user_id     BIGINT      NOT NULL,
    coins       INT         NOT NULL,
    created_at  DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_ticket UNIQUE (session_id, user_id),
    CONSTRAINT fk_ticket_session FOREIGN KEY (session_id) REFERENCES live_sessions (id) ON DELETE CASCADE,
    CONSTRAINT fk_ticket_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE TABLE live_messages (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    session_id  BIGINT       NOT NULL,
    user_id     BIGINT       NULL,
    user_name   VARCHAR(100) NOT NULL,
    kind        VARCHAR(20)  NOT NULL,
    body        VARCHAR(2000) NOT NULL,
    answered    BIT(1)       NOT NULL DEFAULT 0,
    created_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_msg_session FOREIGN KEY (session_id) REFERENCES live_sessions (id) ON DELETE CASCADE,
    INDEX idx_msg_session (session_id, created_at)
);

-- ===================== Zivara Coins =====================
CREATE TABLE coin_settings (
    id                   BIGINT PRIMARY KEY,
    enabled              BIT(1)        NOT NULL DEFAULT 1,
    coins_per_unit       INT           NOT NULL DEFAULT 100,
    spend_fee_percent    INT           NOT NULL DEFAULT 20,
    cashout_fee_percent  INT           NOT NULL DEFAULT 10,
    min_cashout_coins    INT           NOT NULL DEFAULT 1000,
    feature_coins_per_day INT          NOT NULL DEFAULT 200,
    updated_at           DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
);
INSERT INTO coin_settings (id) VALUES (1);

CREATE TABLE coin_packs (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(80)   NOT NULL,
    coins       INT           NOT NULL,
    bonus_coins INT           NOT NULL DEFAULT 0,
    price       DECIMAL(10,2) NOT NULL,
    active      BIT(1)        NOT NULL DEFAULT 1,
    sort_order  INT           NOT NULL DEFAULT 0
);
INSERT INTO coin_packs (name, coins, bonus_coins, price, sort_order) VALUES
('Starter', 200, 0, 2.00, 1), ('Learner', 500, 25, 5.00, 2), ('Scholar', 1000, 100, 10.00, 3), ('Champion', 2000, 300, 20.00, 4);

CREATE TABLE coin_wallets (
    user_id        BIGINT PRIMARY KEY,
    balance        BIGINT NOT NULL DEFAULT 0,
    bonus_balance  BIGINT NOT NULL DEFAULT 0,
    earned_balance BIGINT NOT NULL DEFAULT 0,
    updated_at     DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_wallet_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE TABLE coin_transactions (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT       NULL,
    amount      BIGINT       NOT NULL,
    kind        VARCHAR(30)  NOT NULL,
    reference   VARCHAR(80)  NULL,
    note        VARCHAR(255) NULL,
    created_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX idx_coin_tx_user (user_id, created_at),
    INDEX idx_coin_tx_kind (kind, created_at)
);

CREATE TABLE coin_cashouts (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id      BIGINT        NOT NULL,
    coins        BIGINT        NOT NULL,
    fee_coins    BIGINT        NOT NULL,
    amount       DECIMAL(10,2) NOT NULL,
    method       VARCHAR(40)   NULL,
    account      VARCHAR(120)  NULL,
    status       VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    note         VARCHAR(255)  NULL,
    created_at   DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    decided_at   DATETIME(6)   NULL,
    CONSTRAINT fk_cashout_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

ALTER TABLE orders ADD COLUMN coin_pack_id BIGINT NULL;
ALTER TABLE orders ADD COLUMN coins INT NULL;

-- ===================== School plans and invoices (used in the platform database) =====================
CREATE TABLE platform_plans (
    id                BIGINT AUTO_INCREMENT PRIMARY KEY,
    name              VARCHAR(80)   NOT NULL,
    description       VARCHAR(500)  NULL,
    monthly_base      DECIMAL(10,2) NOT NULL DEFAULT 0,
    price_per_learner DECIMAL(10,2) NOT NULL DEFAULT 0,
    max_users         INT           NULL,
    max_courses       INT           NULL,
    features          VARCHAR(500)  NULL,
    active            BIT(1)        NOT NULL DEFAULT 1,
    sort_order        INT           NOT NULL DEFAULT 0
);
INSERT INTO platform_plans (name, description, monthly_base, price_per_learner, max_users, max_courses, features, sort_order) VALUES
('Starter', 'Small schools and tutors', 0, 0.50, 150, 30, 'courses,quizzes,assignments,flashcards', 1),
('School', 'Full school: live classes, lesson plans, parents', 20, 0.40, 1500, NULL, 'courses,quizzes,assignments,flashcards,live,planning,parents,scorm', 2),
('Premium', 'Groups of schools, own domain and storage', 50, 0.30, NULL, NULL, 'everything,own-domain,own-storage,priority-support', 3);

ALTER TABLE tenants ADD COLUMN plan_id BIGINT NULL;
ALTER TABLE tenants ADD COLUMN billing_email VARCHAR(150) NULL;

CREATE TABLE school_invoices (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id  BIGINT        NOT NULL,
    period     VARCHAR(7)    NOT NULL,
    plan_name  VARCHAR(80)   NOT NULL,
    learners   INT           NOT NULL,
    amount     DECIMAL(10,2) NOT NULL,
    status     VARCHAR(20)   NOT NULL DEFAULT 'ISSUED',
    issued_at  DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    due_at     DATE          NOT NULL,
    paid_at    DATETIME(6)   NULL,
    note       VARCHAR(255)  NULL,
    CONSTRAINT uk_invoice_period UNIQUE (tenant_id, period)
);

-- ===================== Permissions & menus =====================
INSERT INTO permissions (name, display_name, module) VALUES
('plans.create', 'Write lesson plans and schemes of work', 'Teaching'),
('plans.review', 'Check teachers'' lesson plans (HOD / head)', 'Teaching'),
('live.host', 'Host live classes', 'Teaching'),
('coins.manage', 'Manage coins, packs and cash-outs', 'Business');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.name IN ('plans.create', 'live.host') WHERE r.name IN ('INSTRUCTOR', 'ADMIN', 'SYSTEM_OWNER');
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.name IN ('plans.review', 'coins.manage') WHERE r.name IN ('ADMIN', 'SYSTEM_OWNER');

INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, v.name, v.slugname, v.icon, v.description, v.access_name, v.sort_order, 1
FROM section_modules s JOIN (
    SELECT 'Teaching' AS section, 'Lesson plans' AS name, 'instructor/lesson-plans' AS slugname, 'notebook-pen' AS icon, 'Detailed lesson plans (DLP) and schemes of work' AS description, 'plans.create' AS access_name, 6 AS sort_order
    UNION ALL SELECT 'Learning', 'Live classes', 'live', 'radio', 'Join or teach live lessons', 'learning.view', 7
    UNION ALL SELECT 'Learning', 'Wallet', 'wallet', 'coins', 'Zivara Coins: buy, spend, tip, cash out', 'learning.view', 8
    UNION ALL SELECT 'Administration', 'Plan checking', 'admin/lesson-plans', 'clipboard-check', 'Review teachers'' lesson plans', 'plans.review', 23
    UNION ALL SELECT 'Administration', 'Coins & revenue', 'admin/revenue', 'trending-up', 'Coins, cash-outs, school plans and income', 'coins.manage', 24
) v ON v.section = s.name;

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname IN ('instructor/lesson-plans') WHERE r.name IN ('INSTRUCTOR', 'ADMIN', 'SYSTEM_OWNER');
INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname IN ('live', 'wallet') WHERE r.name IN ('STUDENT', 'INSTRUCTOR', 'ADMIN', 'SYSTEM_OWNER');
INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname IN ('admin/lesson-plans', 'admin/revenue') WHERE r.name IN ('ADMIN', 'SYSTEM_OWNER');
