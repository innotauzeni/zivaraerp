-- Assignments (homework set by the course's teacher), learners' submissions and marks.
CREATE TABLE assignments (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    course_id       BIGINT       NOT NULL,
    lesson_id       BIGINT       NULL,
    title           VARCHAR(200) NOT NULL,
    instructions    TEXT         NULL,
    due_at          DATETIME(6)  NULL,
    max_points      INT          NOT NULL DEFAULT 100,
    allow_late      BIT(1)       NOT NULL DEFAULT 1,
    published       BIT(1)       NOT NULL DEFAULT 0,
    attachment_key  VARCHAR(255) NULL,
    attachment_name VARCHAR(255) NULL,
    created_by      BIGINT       NULL,
    created_at      DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at      DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_assignments_course FOREIGN KEY (course_id) REFERENCES courses (id) ON DELETE CASCADE,
    CONSTRAINT fk_assignments_lesson FOREIGN KEY (lesson_id) REFERENCES lessons (id) ON DELETE SET NULL,
    CONSTRAINT fk_assignments_creator FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE SET NULL,
    INDEX idx_assignments_course (course_id, published, due_at)
);

CREATE TABLE assignment_submissions (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    assignment_id BIGINT       NOT NULL,
    user_id       BIGINT       NOT NULL,
    body          TEXT         NULL,
    file_key      VARCHAR(255) NULL,
    file_name     VARCHAR(255) NULL,
    status        VARCHAR(20)  NOT NULL DEFAULT 'SUBMITTED',
    late          BIT(1)       NOT NULL DEFAULT 0,
    submitted_at  DATETIME(6)  NOT NULL,
    points        INT          NULL,
    feedback      TEXT         NULL,
    graded_at     DATETIME(6)  NULL,
    graded_by     BIGINT       NULL,
    CONSTRAINT uk_submission UNIQUE (assignment_id, user_id),
    CONSTRAINT fk_submissions_assignment FOREIGN KEY (assignment_id) REFERENCES assignments (id) ON DELETE CASCADE,
    CONSTRAINT fk_submissions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_submissions_grader FOREIGN KEY (graded_by) REFERENCES users (id) ON DELETE SET NULL,
    INDEX idx_submissions_status (status)
);

-- Parents and guardians follow their children's progress and marks (read-only).
CREATE TABLE parent_links (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    parent_id  BIGINT      NOT NULL,
    student_id BIGINT      NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_parent_link UNIQUE (parent_id, student_id),
    CONSTRAINT fk_parent_links_parent FOREIGN KEY (parent_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_parent_links_student FOREIGN KEY (student_id) REFERENCES users (id) ON DELETE CASCADE
);

-- One-time codes a student gives a parent to link the accounts (valid 7 days).
CREATE TABLE parent_link_codes (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    code       VARCHAR(12) NOT NULL,
    student_id BIGINT      NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    used_at    DATETIME(6) NULL,
    CONSTRAINT uk_parent_code UNIQUE (code),
    CONSTRAINT fk_parent_codes_student FOREIGN KEY (student_id) REFERENCES users (id) ON DELETE CASCADE
);

INSERT INTO roles (name, type, level, description, created_at, updated_at)
VALUES ('PARENT', 'system', 'client', 'Parent or guardian following a learner', NOW(6), NOW(6));

INSERT INTO permissions (name, display_name, module) VALUES ('children.view', 'Follow my children''s progress', 'Learning');
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.name = 'children.view' WHERE r.name IN ('PARENT', 'ADMIN');

INSERT INTO section_modules (name, color, sort_order, status) VALUES ('Family', '#10b981', 1, 1);

INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, v.name, v.slugname, v.icon, v.description, v.access_name, v.sort_order, 1
FROM section_modules s JOIN (
    SELECT 'Learning' AS section, 'Assignments' AS name, 'assignments' AS slugname, 'clipboard-list' AS icon, 'Homework to hand in' AS description, 'learning.view' AS access_name, 3 AS sort_order
    UNION ALL SELECT 'Learning', 'My grades', 'grades', 'graduation-cap', 'Marks and report cards', 'learning.view', 4
    UNION ALL SELECT 'Teaching', 'Assignments & grading', 'instructor/assignments', 'clipboard-check', 'Set homework, mark submissions, gradebook', 'courses.view_own', 4
    UNION ALL SELECT 'Family', 'My children', 'parent/children', 'users', 'Progress, marks and report cards', 'children.view', 1
) v ON v.section = s.name;

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m
  ON m.slugname IN ('assignments', 'grades') AND r.name IN ('STUDENT', 'INSTRUCTOR', 'ADMIN');
INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m
  ON m.slugname = 'instructor/assignments' AND r.name IN ('INSTRUCTOR', 'ADMIN');
INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m
  ON m.slugname = 'parent/children' AND r.name IN ('PARENT', 'ADMIN');
