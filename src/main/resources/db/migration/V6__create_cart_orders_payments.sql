CREATE TABLE cart_items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    course_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_cart_items PRIMARY KEY (id),
    CONSTRAINT uk_cart_items_user_course UNIQUE (user_id, course_id),
    CONSTRAINT fk_cart_items_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_cart_items_course FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE
);

CREATE TABLE orders (
    id BIGINT NOT NULL AUTO_INCREMENT,
    reference VARCHAR(40) NOT NULL,
    user_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    method VARCHAR(20) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    total DECIMAL(10,2) NOT NULL,
    phone VARCHAR(20),
    provider_reference VARCHAR(100),
    poll_url VARCHAR(500),
    redirect_url VARCHAR(500),
    instructions VARCHAR(500),
    failure_reason VARCHAR(255),
    paid_at DATETIME(6),
    refunded_at DATETIME(6),
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_orders PRIMARY KEY (id),
    CONSTRAINT uk_orders_reference UNIQUE (reference),
    CONSTRAINT fk_orders_user FOREIGN KEY (user_id) REFERENCES users(id)
);

CREATE INDEX idx_orders_user ON orders (user_id, created_at);
CREATE INDEX idx_orders_status ON orders (status, created_at);

CREATE TABLE order_items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    course_id BIGINT,
    course_title VARCHAR(150) NOT NULL,
    price DECIMAL(10,2) NOT NULL,
    CONSTRAINT pk_order_items PRIMARY KEY (id),
    CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE CASCADE,
    CONSTRAINT fk_order_items_course FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE SET NULL
);

-- ===================== permissions =====================
INSERT INTO permissions (name, display_name, module) VALUES
('orders.view',   'View all orders', 'Sales'),
('orders.refund', 'Refund orders',   'Sales');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.name IN ('orders.view', 'orders.refund')
WHERE r.name = 'ADMIN';

-- ===================== menu =====================
INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, 'Purchase History', 'purchases', 'receipt', 'Your orders and receipts', 'learning.view', 3, 1
FROM section_modules s WHERE s.name = 'Learning';

INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, 'Orders', 'admin/orders', 'credit-card', 'All orders and payments', 'orders.view', 6, 1
FROM section_modules s WHERE s.name = 'Administration';

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname = 'purchases'
WHERE r.name IN ('ADMIN', 'INSTRUCTOR', 'STUDENT');

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname = 'admin/orders'
WHERE r.name = 'ADMIN';
