-- ===================== System owner and "sign in as" =====================
INSERT INTO roles (name, type, level, description, created_at, updated_at)
VALUES ('SYSTEM_OWNER', 'system', 'platform', 'Owner of the system: everything, including signing in as any user', NOW(6), NOW(6));

INSERT INTO permissions (name, display_name, module) VALUES
('system.owner', 'Own the system (manage owners and platform)', 'Administration'),
('users.impersonate', 'Sign in as another user', 'Administration');

-- the owner role has every permission (kept complete at start-up as new permissions are added)
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p WHERE r.name = 'SYSTEM_OWNER';

-- the owner sees every menu item
INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r CROSS JOIN system_modules m WHERE r.name = 'SYSTEM_OWNER';

CREATE TABLE impersonation_log (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    actor_email    VARCHAR(150) NOT NULL,
    actor_name     VARCHAR(100) NULL,
    target_user_id BIGINT       NULL,
    target_email   VARCHAR(150) NOT NULL,
    target_name    VARCHAR(100) NULL,
    tenant_code    VARCHAR(30)  NULL,
    reason         VARCHAR(500) NULL,
    ip             VARCHAR(64)  NULL,
    started_at     DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX idx_impersonation_started (started_at)
);

-- ===================== Education levels: ECD to tertiary =====================
ALTER TABLE courses ADD COLUMN education_level VARCHAR(30) NULL;
ALTER TABLE users ADD COLUMN education_level VARCHAR(30) NULL;
CREATE INDEX idx_courses_education_level ON courses (education_level);

UPDATE courses SET education_level = 'SECONDARY_A'
 WHERE education_level IS NULL AND (title LIKE '%A Level%' OR title LIKE '%AS &%' OR title LIKE '% AS %');
UPDATE courses SET education_level = 'SECONDARY_O'
 WHERE education_level IS NULL AND (title LIKE '%O Level%' OR title LIKE '%IGCSE%');

-- ===================== Flashcards =====================
CREATE TABLE flashcard_decks (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    owner_id     BIGINT       NOT NULL,
    course_id    BIGINT       NULL,
    title        VARCHAR(150) NOT NULL,
    description  VARCHAR(1000) NULL,
    education_level VARCHAR(30) NULL,
    language     VARCHAR(20)  NOT NULL DEFAULT 'en-GB',
    kid_friendly BIT(1)       NOT NULL DEFAULT 0,
    published    BIT(1)       NOT NULL DEFAULT 1,
    created_at   DATETIME(6)  NOT NULL,
    updated_at   DATETIME(6)  NOT NULL,
    CONSTRAINT fk_decks_owner FOREIGN KEY (owner_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_decks_course FOREIGN KEY (course_id) REFERENCES courses (id) ON DELETE CASCADE,
    INDEX idx_decks_course (course_id)
);

CREATE TABLE flashcards (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    deck_id    BIGINT       NOT NULL,
    front_text VARCHAR(1000) NOT NULL,
    back_text  VARCHAR(2000) NOT NULL,
    image_key  VARCHAR(255) NULL,
    sort_order INT          NOT NULL DEFAULT 0,
    created_at DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_cards_deck FOREIGN KEY (deck_id) REFERENCES flashcard_decks (id) ON DELETE CASCADE,
    INDEX idx_cards_deck (deck_id, sort_order)
);

-- spaced repetition (Leitner boxes 0-5) per learner and card
CREATE TABLE flashcard_reviews (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT      NOT NULL,
    card_id     BIGINT      NOT NULL,
    box         INT         NOT NULL DEFAULT 0,
    reps        INT         NOT NULL DEFAULT 0,
    lapses      INT         NOT NULL DEFAULT 0,
    due_at      DATETIME(6) NOT NULL,
    reviewed_at DATETIME(6) NOT NULL,
    CONSTRAINT uk_review UNIQUE (user_id, card_id),
    CONSTRAINT fk_reviews_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_reviews_card FOREIGN KEY (card_id) REFERENCES flashcards (id) ON DELETE CASCADE,
    INDEX idx_reviews_due (user_id, due_at)
);

-- stars young learners earn (flashcards, games)
CREATE TABLE learner_stars (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id    BIGINT      NOT NULL,
    stars      INT         NOT NULL,
    reason     VARCHAR(60) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_stars_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_stars_user (user_id, created_at)
);

-- ===================== SCORM 1.2 / 2004 packages =====================
CREATE TABLE scorm_packages (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    lesson_id   BIGINT       NOT NULL,
    version     VARCHAR(10)  NOT NULL,
    title       VARCHAR(255) NULL,
    entry_href  VARCHAR(500) NOT NULL,
    base_key    VARCHAR(255) NOT NULL,
    file_count  INT          NOT NULL,
    size_bytes  BIGINT       NOT NULL,
    created_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_scorm_lesson UNIQUE (lesson_id),
    CONSTRAINT fk_scorm_lesson FOREIGN KEY (lesson_id) REFERENCES lessons (id) ON DELETE CASCADE
);

CREATE TABLE scorm_registrations (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    lesson_id     BIGINT      NOT NULL,
    user_id       BIGINT      NOT NULL,
    cmi_json      MEDIUMTEXT  NULL,
    status        VARCHAR(30) NULL,
    score_raw     DECIMAL(7,2) NULL,
    completed     BIT(1)      NOT NULL DEFAULT 0,
    updated_at    DATETIME(6) NOT NULL,
    CONSTRAINT uk_scorm_reg UNIQUE (lesson_id, user_id),
    CONSTRAINT fk_scorm_reg_lesson FOREIGN KEY (lesson_id) REFERENCES lessons (id) ON DELETE CASCADE,
    CONSTRAINT fk_scorm_reg_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

-- ===================== Menus =====================
INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, v.name, v.slugname, v.icon, v.description, v.access_name, v.sort_order, 1
FROM section_modules s JOIN (
    SELECT 'Learning' AS section, 'Flashcards' AS name, 'flashcards' AS slugname, 'layers' AS icon, 'Study and make flashcards' AS description, 'learning.view' AS access_name, 5 AS sort_order
    UNION ALL SELECT 'Learning', 'Kids zone', 'kids', 'smile', 'Games, picture cards and stars for young learners', 'learning.view', 6
    UNION ALL SELECT 'Teaching', 'Flashcards', 'instructor/flashcards', 'layers', 'Flashcard decks for your courses', 'courses.view_own', 5
) v ON v.section = s.name;

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m
  ON m.slugname IN ('flashcards', 'kids') AND r.name IN ('STUDENT', 'INSTRUCTOR', 'ADMIN', 'SYSTEM_OWNER');
INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m
  ON m.slugname = 'instructor/flashcards' AND r.name IN ('INSTRUCTOR', 'ADMIN', 'SYSTEM_OWNER');
