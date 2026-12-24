-- ===================== Reviews =====================
CREATE TABLE course_reviews (
    id BIGINT NOT NULL AUTO_INCREMENT,
    course_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    rating INT NOT NULL,
    comment VARCHAR(2000),
    reply VARCHAR(2000),
    replied_at DATETIME(6),
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_course_reviews PRIMARY KEY (id),
    CONSTRAINT uk_course_reviews_user UNIQUE (course_id, user_id),
    CONSTRAINT ck_course_reviews_rating CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT fk_course_reviews_course FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE,
    CONSTRAINT fk_course_reviews_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX idx_course_reviews_course ON course_reviews (course_id, created_at);

-- ===================== Quizzes & exams =====================
CREATE TABLE assessments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    course_id BIGINT NOT NULL,
    lesson_id BIGINT,
    type VARCHAR(20) NOT NULL,
    title VARCHAR(150) NOT NULL,
    description VARCHAR(2000),
    time_limit_minutes INT,
    pass_mark_percent INT NOT NULL,
    max_attempts INT,
    shuffle_questions BIT(1) NOT NULL DEFAULT 1,
    show_answers BIT(1) NOT NULL DEFAULT 1,
    published BIT(1) NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_assessments PRIMARY KEY (id),
    CONSTRAINT uk_assessments_lesson UNIQUE (lesson_id),
    CONSTRAINT fk_assessments_course FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE,
    CONSTRAINT fk_assessments_lesson FOREIGN KEY (lesson_id) REFERENCES lessons(id) ON DELETE CASCADE
);

CREATE TABLE questions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    assessment_id BIGINT NOT NULL,
    text VARCHAR(2000) NOT NULL,
    type VARCHAR(20) NOT NULL,
    points INT NOT NULL,
    explanation VARCHAR(2000),
    sort_order INT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_questions PRIMARY KEY (id),
    CONSTRAINT fk_questions_assessment FOREIGN KEY (assessment_id) REFERENCES assessments(id) ON DELETE CASCADE
);

CREATE TABLE question_options (
    id BIGINT NOT NULL AUTO_INCREMENT,
    question_id BIGINT NOT NULL,
    text VARCHAR(500) NOT NULL,
    correct BIT(1) NOT NULL,
    sort_order INT NOT NULL,
    CONSTRAINT pk_question_options PRIMARY KEY (id),
    CONSTRAINT fk_question_options_question FOREIGN KEY (question_id) REFERENCES questions(id) ON DELETE CASCADE
);

CREATE TABLE assessment_attempts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    assessment_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    started_at DATETIME(6) NOT NULL,
    deadline_at DATETIME(6),
    submitted_at DATETIME(6),
    score_points INT NOT NULL DEFAULT 0,
    max_points INT NOT NULL DEFAULT 0,
    percent INT NOT NULL DEFAULT 0,
    passed BIT(1) NOT NULL DEFAULT 0,
    question_order VARCHAR(2000),
    CONSTRAINT pk_assessment_attempts PRIMARY KEY (id),
    CONSTRAINT fk_attempts_assessment FOREIGN KEY (assessment_id) REFERENCES assessments(id) ON DELETE CASCADE,
    CONSTRAINT fk_attempts_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX idx_attempts_user ON assessment_attempts (assessment_id, user_id);

CREATE TABLE attempt_answers (
    id BIGINT NOT NULL AUTO_INCREMENT,
    attempt_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    selected_option_ids VARCHAR(500),
    correct BIT(1) NOT NULL,
    points_awarded INT NOT NULL,
    CONSTRAINT pk_attempt_answers PRIMARY KEY (id),
    CONSTRAINT uk_attempt_answers UNIQUE (attempt_id, question_id),
    CONSTRAINT fk_answers_attempt FOREIGN KEY (attempt_id) REFERENCES assessment_attempts(id) ON DELETE CASCADE,
    CONSTRAINT fk_answers_question FOREIGN KEY (question_id) REFERENCES questions(id) ON DELETE CASCADE
);

-- ===================== Certificates =====================
CREATE TABLE certificates (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(20) NOT NULL,
    user_id BIGINT NOT NULL,
    course_id BIGINT NOT NULL,
    learner_name VARCHAR(100) NOT NULL,
    course_title VARCHAR(150) NOT NULL,
    instructor_name VARCHAR(100) NOT NULL,
    exam_percent INT,
    issued_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_certificates PRIMARY KEY (id),
    CONSTRAINT uk_certificates_code UNIQUE (code),
    CONSTRAINT uk_certificates_user_course UNIQUE (user_id, course_id),
    CONSTRAINT fk_certificates_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_certificates_course FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE
);

-- ===================== Lesson resources =====================
CREATE TABLE lesson_resources (
    id BIGINT NOT NULL AUTO_INCREMENT,
    lesson_id BIGINT NOT NULL,
    title VARCHAR(150) NOT NULL,
    file_key VARCHAR(255) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(120) NOT NULL,
    size_bytes BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_lesson_resources PRIMARY KEY (id),
    CONSTRAINT fk_lesson_resources_lesson FOREIGN KEY (lesson_id) REFERENCES lessons(id) ON DELETE CASCADE
);

-- ===================== Reels =====================
CREATE TABLE reels (
    id BIGINT NOT NULL AUTO_INCREMENT,
    author_id BIGINT NOT NULL,
    course_id BIGINT,
    caption VARCHAR(500),
    video_key VARCHAR(255) NOT NULL,
    duration_seconds INT NOT NULL DEFAULT 0,
    views BIGINT NOT NULL DEFAULT 0,
    likes BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_reels PRIMARY KEY (id),
    CONSTRAINT fk_reels_author FOREIGN KEY (author_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_reels_course FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE SET NULL
);
CREATE INDEX idx_reels_created ON reels (created_at);

CREATE TABLE reel_likes (
    reel_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_reel_likes PRIMARY KEY (reel_id, user_id),
    CONSTRAINT fk_reel_likes_reel FOREIGN KEY (reel_id) REFERENCES reels(id) ON DELETE CASCADE,
    CONSTRAINT fk_reel_likes_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

-- ===================== Permissions =====================
INSERT INTO permissions (name, display_name, module) VALUES ('reels.create', 'Post learning reels', 'Content');
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.name = 'reels.create' WHERE r.name IN ('ADMIN', 'INSTRUCTOR');

-- ===================== Menu =====================
INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, v.name, v.slugname, v.icon, v.description, v.access_name, v.sort_order, 1
FROM section_modules s JOIN (
    SELECT 'Learning' AS section, 'Reels' AS name, 'reels' AS slugname, 'clapperboard' AS icon,
           'Short learning videos' AS description, NULL AS access_name, 4 AS sort_order
    UNION ALL SELECT 'Learning', 'Certificates', 'certificates', 'award', 'Your course certificates', 'learning.view', 5
    UNION ALL SELECT 'Teaching', 'Quizzes & exams', 'instructor/assessments', 'clipboard-check', 'Questions, results and marks', 'courses.view_own', 4
    UNION ALL SELECT 'Teaching', 'My reels', 'instructor/reels', 'video', 'Post short videos', 'reels.create', 5
) v ON v.section = s.name;

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname IN ('reels', 'certificates')
WHERE r.name IN ('ADMIN', 'INSTRUCTOR', 'STUDENT');

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname IN ('instructor/assessments', 'instructor/reels')
WHERE r.name IN ('ADMIN', 'INSTRUCTOR');
