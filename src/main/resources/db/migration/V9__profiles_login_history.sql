-- ===================== Profiles =====================
ALTER TABLE users
    ADD COLUMN headline VARCHAR(120) AFTER email,
    ADD COLUMN bio VARCHAR(2000) AFTER headline,
    ADD COLUMN phone VARCHAR(30) AFTER bio,
    ADD COLUMN avatar_key VARCHAR(255) AFTER phone,
    ADD COLUMN last_login_at DATETIME(6) AFTER status;

-- ===================== Login history =====================
CREATE TABLE login_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT,
    email VARCHAR(150) NOT NULL,
    success BIT(1) NOT NULL,
    reason VARCHAR(100),
    ip_address VARCHAR(45),
    user_agent VARCHAR(255),
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_login_events PRIMARY KEY (id),
    CONSTRAINT fk_login_events_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX idx_login_events_user ON login_events (user_id, created_at);
CREATE INDEX idx_login_events_email ON login_events (email, created_at);

-- ===================== Menu: profile for everyone =====================
INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, 'My profile', 'profile', 'user-round', 'Your details, password and sign-in activity', NULL, 2, 1
FROM section_modules s WHERE s.name = 'Overview';

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname = 'profile'
WHERE r.name IN ('ADMIN', 'INSTRUCTOR', 'STUDENT');
