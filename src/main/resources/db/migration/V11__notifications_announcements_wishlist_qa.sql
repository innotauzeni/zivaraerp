-- ===================== Notifications =====================
CREATE TABLE notifications (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    type VARCHAR(40) NOT NULL,
    title VARCHAR(200) NOT NULL,
    body VARCHAR(1000),
    link VARCHAR(300),
    read_at DATETIME(6),
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_notifications PRIMARY KEY (id),
    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX idx_notifications_user ON notifications (user_id, created_at);
CREATE INDEX idx_notifications_unread ON notifications (user_id, read_at);

-- ===================== Course announcements =====================
CREATE TABLE course_announcements (
    id BIGINT NOT NULL AUTO_INCREMENT,
    course_id BIGINT NOT NULL,
    author_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    body TEXT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_course_announcements PRIMARY KEY (id),
    CONSTRAINT fk_course_announcements_course FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE,
    CONSTRAINT fk_course_announcements_author FOREIGN KEY (author_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX idx_course_announcements_course ON course_announcements (course_id, created_at);

-- ===================== Wishlist =====================
CREATE TABLE wishlist_items (
    user_id BIGINT NOT NULL,
    course_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_wishlist_items PRIMARY KEY (user_id, course_id),
    CONSTRAINT fk_wishlist_items_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_wishlist_items_course FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE
);

-- ===================== Lesson Q&A =====================
CREATE TABLE lesson_questions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    course_id BIGINT NOT NULL,
    lesson_id BIGINT,
    user_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    body VARCHAR(4000),
    answer_count INT NOT NULL DEFAULT 0,
    instructor_answered BIT(1) NOT NULL DEFAULT 0,
    resolved BIT(1) NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_lesson_questions PRIMARY KEY (id),
    CONSTRAINT fk_lesson_questions_course FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE,
    CONSTRAINT fk_lesson_questions_lesson FOREIGN KEY (lesson_id) REFERENCES lessons(id) ON DELETE SET NULL,
    CONSTRAINT fk_lesson_questions_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX idx_lesson_questions_course ON lesson_questions (course_id, created_at);
CREATE INDEX idx_lesson_questions_lesson ON lesson_questions (lesson_id, created_at);

CREATE TABLE lesson_answers (
    id BIGINT NOT NULL AUTO_INCREMENT,
    question_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    body VARCHAR(4000) NOT NULL,
    by_instructor BIT(1) NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_lesson_answers PRIMARY KEY (id),
    CONSTRAINT fk_lesson_answers_question FOREIGN KEY (question_id) REFERENCES lesson_questions(id) ON DELETE CASCADE,
    CONSTRAINT fk_lesson_answers_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX idx_lesson_answers_question ON lesson_answers (question_id, created_at);

-- ===================== Menu =====================
INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, v.name, v.slugname, v.icon, v.description, v.access_name, v.sort_order, 1
FROM section_modules s JOIN (
    SELECT 'Learning' AS section, 'Wishlist' AS name, 'wishlist' AS slugname, 'heart' AS icon,
           'Courses saved for later' AS description, 'learning.view' AS access_name, 6 AS sort_order
    UNION ALL SELECT 'Learning', 'Notifications', 'notifications', 'bell', 'Updates about your courses', NULL, 7
    UNION ALL SELECT 'Teaching', 'Q&A', 'instructor/questions', 'messages-square', 'Answer learners'' questions', 'courses.view_own', 6
) v ON v.section = s.name;

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname IN ('wishlist', 'notifications')
WHERE r.name IN ('ADMIN', 'INSTRUCTOR', 'STUDENT');

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname = 'instructor/questions'
WHERE r.name IN ('ADMIN', 'INSTRUCTOR');
