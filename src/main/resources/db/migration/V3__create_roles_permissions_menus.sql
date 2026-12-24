-- ===================== Roles & permissions =====================
CREATE TABLE roles (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(50) NOT NULL,
    type VARCHAR(20) NOT NULL,
    level VARCHAR(20) NOT NULL,
    description VARCHAR(255),
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_roles PRIMARY KEY (id),
    CONSTRAINT uk_roles_name UNIQUE (name)
);

CREATE TABLE permissions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    display_name VARCHAR(150) NOT NULL,
    module VARCHAR(50) NOT NULL,
    is_active BIT(1) NOT NULL DEFAULT 1,
    CONSTRAINT pk_permissions PRIMARY KEY (id),
    CONSTRAINT uk_permissions_name UNIQUE (name)
);

CREATE TABLE role_permissions (
    role_id BIGINT NOT NULL,
    permission_id BIGINT NOT NULL,
    CONSTRAINT pk_role_permissions PRIMARY KEY (role_id, permission_id),
    CONSTRAINT fk_role_permissions_role FOREIGN KEY (role_id) REFERENCES roles(id) ON DELETE CASCADE,
    CONSTRAINT fk_role_permissions_permission FOREIGN KEY (permission_id) REFERENCES permissions(id) ON DELETE CASCADE
);

CREATE TABLE user_roles (
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    CONSTRAINT pk_user_roles PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles(id)
);

-- ===================== Dynamic menu =====================
CREATE TABLE section_modules (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    color VARCHAR(20) NOT NULL,
    sort_order INT NOT NULL,
    status BIT(1) NOT NULL DEFAULT 1,
    CONSTRAINT pk_section_modules PRIMARY KEY (id)
);

CREATE TABLE system_modules (
    id BIGINT NOT NULL AUTO_INCREMENT,
    section_module_id BIGINT NOT NULL,
    name VARCHAR(100) NOT NULL,
    slugname VARCHAR(150) NOT NULL,
    icon VARCHAR(50) NOT NULL,
    description VARCHAR(255),
    access_name VARCHAR(100),
    sort_order INT NOT NULL,
    is_active BIT(1) NOT NULL DEFAULT 1,
    CONSTRAINT pk_system_modules PRIMARY KEY (id),
    CONSTRAINT uk_system_modules_slugname UNIQUE (slugname),
    CONSTRAINT fk_system_modules_section FOREIGN KEY (section_module_id) REFERENCES section_modules(id)
);

CREATE TABLE submodules (
    id BIGINT NOT NULL AUTO_INCREMENT,
    module_id BIGINT NOT NULL,
    name VARCHAR(100) NOT NULL,
    icon VARCHAR(50) NOT NULL,
    route VARCHAR(200) NOT NULL,
    access_name VARCHAR(100),
    sort_order INT NOT NULL,
    is_active BIT(1) NOT NULL DEFAULT 1,
    CONSTRAINT pk_submodules PRIMARY KEY (id),
    CONSTRAINT fk_submodules_module FOREIGN KEY (module_id) REFERENCES system_modules(id) ON DELETE CASCADE
);

CREATE TABLE role_menus (
    role_id BIGINT NOT NULL,
    system_module_id BIGINT NOT NULL,
    CONSTRAINT pk_role_menus PRIMARY KEY (role_id, system_module_id),
    CONSTRAINT fk_role_menus_role FOREIGN KEY (role_id) REFERENCES roles(id) ON DELETE CASCADE,
    CONSTRAINT fk_role_menus_module FOREIGN KEY (system_module_id) REFERENCES system_modules(id) ON DELETE CASCADE
);

-- ===================== Refresh tokens =====================
CREATE TABLE refresh_tokens (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    is_revoked BIT(1) NOT NULL DEFAULT 0,
    auth_method VARCHAR(20) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    ip_address VARCHAR(45),
    user_agent VARCHAR(255),
    CONSTRAINT pk_refresh_tokens PRIMARY KEY (id),
    CONSTRAINT uk_refresh_tokens_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

-- ===================== Seed: roles =====================
INSERT INTO roles (name, type, level, description, created_at, updated_at) VALUES
('ADMIN',      'system', 'platform', 'Platform administrator',            NOW(6), NOW(6)),
('INSTRUCTOR', 'system', 'client',   'Creates and sells courses',         NOW(6), NOW(6)),
('STUDENT',    'system', 'client',   'Enrolls in and takes courses',      NOW(6), NOW(6));

-- ===================== Seed: permissions =====================
INSERT INTO permissions (name, display_name, module) VALUES
('learning.view',      'View my learning',          'Learning'),
('categories.manage',  'Manage categories',         'Catalog'),
('courses.view_own',   'View own courses',          'Courses'),
('courses.create',     'Create courses',            'Courses'),
('courses.edit',       'Edit own courses',          'Courses'),
('courses.publish',    'Publish own courses',       'Courses'),
('courses.delete',     'Delete own courses',        'Courses'),
('courses.manage_all', 'Manage any course',         'Courses'),
('users.view',         'View users',                'Users'),
('users.manage',       'Manage users and roles',    'Users'),
('roles.manage',       'Manage roles & permissions','Security'),
('menus.manage',       'Manage menus',              'Security');

-- ADMIN gets every permission
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p WHERE r.name = 'ADMIN';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p
  ON p.name IN ('learning.view','courses.view_own','courses.create','courses.edit','courses.publish','courses.delete')
WHERE r.name = 'INSTRUCTOR';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.name IN ('learning.view')
WHERE r.name = 'STUDENT';

-- ===================== Seed: menu =====================
INSERT INTO section_modules (name, color, sort_order, status) VALUES
('Learning',       '#0ea5e9', 1, 1),
('Teaching',       '#8b5cf6', 2, 1),
('Administration', '#ef4444', 3, 1);

INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, v.name, v.slugname, v.icon, v.description, v.access_name, v.sort_order, 1
FROM section_modules s JOIN (
    SELECT 'Learning' AS section, 'My Learning' AS name, 'my-learning' AS slugname, 'book-open' AS icon, 'Courses you are enrolled in' AS description, 'learning.view' AS access_name, 1 AS sort_order
    UNION ALL SELECT 'Learning', 'Browse Courses', 'courses', 'search', 'Course catalog', NULL, 2
    UNION ALL SELECT 'Teaching', 'My Courses', 'instructor/courses', 'presentation', 'Courses you teach', 'courses.view_own', 1
    UNION ALL SELECT 'Administration', 'Users', 'admin/users', 'users', 'Manage users and their roles', 'users.view', 1
    UNION ALL SELECT 'Administration', 'Roles & Permissions', 'admin/roles', 'shield', 'Roles, permissions and menus per role', 'roles.manage', 2
    UNION ALL SELECT 'Administration', 'Categories', 'admin/categories', 'tags', 'Course categories', 'categories.manage', 3
    UNION ALL SELECT 'Administration', 'All Courses', 'admin/courses', 'layers', 'Every course on the platform', 'courses.manage_all', 4
    UNION ALL SELECT 'Administration', 'Menus', 'admin/menus', 'menu', 'Sidebar sections and items', 'menus.manage', 5
) v ON v.section = s.name;

INSERT INTO submodules (module_id, name, icon, route, access_name, sort_order, is_active)
SELECT m.id, v.name, v.icon, v.route, v.access_name, v.sort_order, 1
FROM system_modules m JOIN (
    SELECT 'instructor/courses' AS slugname, 'All my courses' AS name, 'list' AS icon, '/instructor/courses' AS route, 'courses.view_own' AS access_name, 1 AS sort_order
    UNION ALL SELECT 'instructor/courses', 'Create course', 'plus', '/instructor/courses/new', 'courses.create', 2
) v ON v.slugname = m.slugname;

-- ADMIN sees every menu item
INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r CROSS JOIN system_modules m WHERE r.name = 'ADMIN';

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m
  ON m.slugname IN ('my-learning', 'courses', 'instructor/courses')
WHERE r.name = 'INSTRUCTOR';

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m
  ON m.slugname IN ('my-learning', 'courses')
WHERE r.name = 'STUDENT';

-- ===================== Move existing users to user_roles =====================
INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id FROM users u
JOIN roles r ON r.name = CASE WHEN u.role IN ('ADMIN', 'INSTRUCTOR', 'STUDENT') THEN u.role ELSE 'STUDENT' END;

ALTER TABLE users DROP COLUMN role;
