-- ===================== Coupons =====================
CREATE TABLE coupons (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(40) NOT NULL,
    discount_type VARCHAR(20) NOT NULL,
    discount_value DECIMAL(10,2) NOT NULL,
    course_id BIGINT,
    instructor_id BIGINT,
    created_by BIGINT NOT NULL,
    max_redemptions INT,
    redemptions INT NOT NULL DEFAULT 0,
    starts_at DATETIME(6),
    expires_at DATETIME(6),
    is_active BIT(1) NOT NULL DEFAULT 1,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_coupons PRIMARY KEY (id),
    CONSTRAINT uk_coupons_code UNIQUE (code),
    CONSTRAINT fk_coupons_course FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE,
    CONSTRAINT fk_coupons_instructor FOREIGN KEY (instructor_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_coupons_created_by FOREIGN KEY (created_by) REFERENCES users(id)
);

-- ===================== Order pricing details =====================
ALTER TABLE orders
    ADD COLUMN subtotal DECIMAL(10,2) NOT NULL DEFAULT 0 AFTER currency,
    ADD COLUMN discount_total DECIMAL(10,2) NOT NULL DEFAULT 0 AFTER subtotal,
    ADD COLUMN coupon_code VARCHAR(40) AFTER discount_total;
UPDATE orders SET subtotal = total;

ALTER TABLE order_items
    ADD COLUMN list_price DECIMAL(10,2) NOT NULL DEFAULT 0 AFTER course_title,
    ADD COLUMN discount DECIMAL(10,2) NOT NULL DEFAULT 0 AFTER list_price,
    ADD COLUMN instructor_id BIGINT,
    ADD CONSTRAINT fk_order_items_instructor FOREIGN KEY (instructor_id) REFERENCES users(id);
UPDATE order_items SET list_price = price;
UPDATE order_items oi JOIN courses c ON c.id = oi.course_id SET oi.instructor_id = c.instructor_id;

-- ===================== Earnings & payouts =====================
CREATE TABLE payouts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    instructor_id BIGINT NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    reference VARCHAR(100),
    note VARCHAR(255),
    created_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_payouts PRIMARY KEY (id),
    CONSTRAINT fk_payouts_instructor FOREIGN KEY (instructor_id) REFERENCES users(id),
    CONSTRAINT fk_payouts_created_by FOREIGN KEY (created_by) REFERENCES users(id)
);

CREATE TABLE instructor_earnings (
    id BIGINT NOT NULL AUTO_INCREMENT,
    instructor_id BIGINT NOT NULL,
    order_item_id BIGINT NOT NULL,
    course_id BIGINT,
    course_title VARCHAR(150) NOT NULL,
    type VARCHAR(20) NOT NULL,
    gross DECIMAL(10,2) NOT NULL,
    platform_fee DECIMAL(10,2) NOT NULL,
    net DECIMAL(10,2) NOT NULL,
    status VARCHAR(20) NOT NULL,
    payout_id BIGINT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_instructor_earnings PRIMARY KEY (id),
    CONSTRAINT uk_earnings_item_type UNIQUE (order_item_id, type),
    CONSTRAINT fk_earnings_instructor FOREIGN KEY (instructor_id) REFERENCES users(id),
    CONSTRAINT fk_earnings_order_item FOREIGN KEY (order_item_id) REFERENCES order_items(id),
    CONSTRAINT fk_earnings_course FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE SET NULL,
    CONSTRAINT fk_earnings_payout FOREIGN KEY (payout_id) REFERENCES payouts(id)
);

CREATE INDEX idx_earnings_instructor_status ON instructor_earnings (instructor_id, status);
CREATE INDEX idx_earnings_created ON instructor_earnings (created_at);

-- Backfill earnings for orders paid before this migration (default 70% instructor share)
INSERT INTO instructor_earnings (instructor_id, order_item_id, course_id, course_title, type, gross, platform_fee, net,
                                 status, created_at, updated_at)
SELECT oi.instructor_id, oi.id, oi.course_id, oi.course_title, 'SALE', oi.price,
       ROUND(oi.price * 0.30, 2), oi.price - ROUND(oi.price * 0.30, 2), 'AVAILABLE',
       COALESCE(o.paid_at, o.created_at), NOW(6)
FROM order_items oi JOIN orders o ON o.id = oi.order_id
WHERE o.status = 'PAID' AND oi.instructor_id IS NOT NULL AND oi.price > 0;

-- ===================== Permissions =====================
INSERT INTO permissions (name, display_name, module) VALUES
('coupons.manage_own', 'Manage own coupons',        'Sales'),
('coupons.manage_all', 'Manage all coupons',        'Sales'),
('earnings.view_own',  'View own earnings',         'Sales'),
('payouts.manage',     'Manage instructor payouts', 'Sales'),
('reports.view',       'View platform reports',     'Reports');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p
  ON p.name IN ('coupons.manage_own', 'coupons.manage_all', 'earnings.view_own', 'payouts.manage', 'reports.view')
WHERE r.name = 'ADMIN';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.name IN ('coupons.manage_own', 'earnings.view_own')
WHERE r.name = 'INSTRUCTOR';

-- ===================== Menu =====================
INSERT INTO section_modules (name, color, sort_order, status) VALUES ('Overview', '#10b981', 0, 1);

INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, v.name, v.slugname, v.icon, v.description, v.access_name, v.sort_order, 1
FROM section_modules s JOIN (
    SELECT 'Overview' AS section, 'Dashboard' AS name, 'dashboard' AS slugname, 'layout-dashboard' AS icon,
           'Your overview' AS description, NULL AS access_name, 1 AS sort_order
    UNION ALL SELECT 'Teaching', 'Coupons', 'instructor/coupons', 'ticket-percent', 'Discount codes for your courses', 'coupons.manage_own', 2
    UNION ALL SELECT 'Teaching', 'Earnings', 'instructor/earnings', 'wallet', 'Revenue and payouts', 'earnings.view_own', 3
    UNION ALL SELECT 'Administration', 'Coupons', 'admin/coupons', 'ticket-percent', 'All coupons and site-wide codes', 'coupons.manage_all', 7
    UNION ALL SELECT 'Administration', 'Payouts', 'admin/payouts', 'banknote', 'Instructor balances and payouts', 'payouts.manage', 8
) v ON v.section = s.name;

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m
  ON m.slugname IN ('dashboard', 'instructor/coupons', 'instructor/earnings', 'admin/coupons', 'admin/payouts')
WHERE r.name = 'ADMIN';

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m
  ON m.slugname IN ('dashboard', 'instructor/coupons', 'instructor/earnings')
WHERE r.name = 'INSTRUCTOR';

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname = 'dashboard'
WHERE r.name = 'STUDENT';
