-- ===================== Organisations =====================
CREATE TABLE organizations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(150) NOT NULL,
    slug VARCHAR(170) NOT NULL,
    type VARCHAR(20) NOT NULL,
    contact_email VARCHAR(150) NOT NULL,
    created_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_organizations PRIMARY KEY (id),
    CONSTRAINT uk_organizations_slug UNIQUE (slug),
    CONSTRAINT fk_organizations_created_by FOREIGN KEY (created_by) REFERENCES users(id)
);

CREATE TABLE organization_members (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organization_id BIGINT NOT NULL,
    user_id BIGINT,
    email VARCHAR(150) NOT NULL,
    role VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    invited_at DATETIME(6) NOT NULL,
    joined_at DATETIME(6),
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_organization_members PRIMARY KEY (id),
    CONSTRAINT uk_org_members_email UNIQUE (organization_id, email),
    CONSTRAINT fk_org_members_org FOREIGN KEY (organization_id) REFERENCES organizations(id) ON DELETE CASCADE,
    CONSTRAINT fk_org_members_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX idx_org_members_email ON organization_members (email, status);
CREATE INDEX idx_org_members_user ON organization_members (user_id, status);

CREATE TABLE organization_subscriptions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organization_id BIGINT NOT NULL,
    category_id BIGINT,
    seats INT NOT NULL,
    period VARCHAR(20) NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    status VARCHAR(20) NOT NULL,
    starts_at DATETIME(6),
    ends_at DATETIME(6),
    distributed_at DATETIME(6),
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_organization_subscriptions PRIMARY KEY (id),
    CONSTRAINT fk_org_subscriptions_org FOREIGN KEY (organization_id) REFERENCES organizations(id) ON DELETE CASCADE,
    CONSTRAINT fk_org_subscriptions_category FOREIGN KEY (category_id) REFERENCES categories(id) ON DELETE SET NULL
);

CREATE TABLE seat_licenses (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organization_id BIGINT NOT NULL,
    course_id BIGINT NOT NULL,
    seats_total INT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_seat_licenses PRIMARY KEY (id),
    CONSTRAINT uk_seat_licenses_org_course UNIQUE (organization_id, course_id),
    CONSTRAINT fk_seat_licenses_org FOREIGN KEY (organization_id) REFERENCES organizations(id) ON DELETE CASCADE,
    CONSTRAINT fk_seat_licenses_course FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE
);

CREATE TABLE seat_assignments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    license_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_seat_assignments PRIMARY KEY (id),
    CONSTRAINT uk_seat_assignments UNIQUE (license_id, user_id),
    CONSTRAINT fk_seat_assignments_license FOREIGN KEY (license_id) REFERENCES seat_licenses(id) ON DELETE CASCADE,
    CONSTRAINT fk_seat_assignments_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

-- ===================== Orders, enrollments, earnings =====================
ALTER TABLE orders
    ADD COLUMN kind VARCHAR(20) NOT NULL DEFAULT 'COURSES' AFTER status,
    ADD COLUMN organization_id BIGINT AFTER kind,
    ADD COLUMN subscription_id BIGINT AFTER organization_id,
    ADD CONSTRAINT fk_orders_organization FOREIGN KEY (organization_id) REFERENCES organizations(id),
    ADD CONSTRAINT fk_orders_subscription FOREIGN KEY (subscription_id) REFERENCES organization_subscriptions(id);

ALTER TABLE order_items ADD COLUMN quantity INT NOT NULL DEFAULT 1 AFTER course_title;

ALTER TABLE enrollments
    ADD COLUMN organization_id BIGINT,
    ADD COLUMN subscription_id BIGINT,
    ADD CONSTRAINT fk_enrollments_organization FOREIGN KEY (organization_id) REFERENCES organizations(id) ON DELETE CASCADE,
    ADD CONSTRAINT fk_enrollments_subscription FOREIGN KEY (subscription_id) REFERENCES organization_subscriptions(id) ON DELETE CASCADE;
CREATE INDEX idx_enrollments_subscription ON enrollments (subscription_id);

-- several instructors share one subscription order item
ALTER TABLE instructor_earnings ADD CONSTRAINT uk_earnings_item_type_instructor UNIQUE (order_item_id, type, instructor_id);
ALTER TABLE instructor_earnings DROP INDEX uk_earnings_item_type;

-- ===================== Permissions =====================
INSERT INTO permissions (name, display_name, module) VALUES
('organizations.manage', 'Manage all organisations',   'Organisations'),
('orders.confirm',       'Confirm invoice payments',   'Sales');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.name IN ('organizations.manage', 'orders.confirm')
WHERE r.name = 'ADMIN';

-- ===================== Menu =====================
UPDATE section_modules SET sort_order = 4 WHERE name = 'Administration';
INSERT INTO section_modules (name, color, sort_order, status) VALUES ('Business', '#f59e0b', 3, 1);

INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, 'Organisations', 'organizations', 'building-2', 'Teams, seats and subscriptions', NULL, 1, 1
FROM section_modules s WHERE s.name = 'Business';

INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, 'Organisations', 'admin/organizations', 'building-2', 'Every organisation, subscriptions and revenue share', 'organizations.manage', 9, 1
FROM section_modules s WHERE s.name = 'Administration';

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname = 'organizations'
WHERE r.name IN ('ADMIN', 'INSTRUCTOR', 'STUDENT');

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname = 'admin/organizations'
WHERE r.name = 'ADMIN';
