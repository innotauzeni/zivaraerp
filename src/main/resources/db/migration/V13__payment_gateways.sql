-- ===================== Payment gateways (managed in the admin UI) =====================
CREATE TABLE payment_gateways (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(60) NOT NULL,               -- used in the webhook URL: /payments/gateways/{code}/webhook
    name VARCHAR(100) NOT NULL,              -- shown to buyers
    type VARCHAR(20) NOT NULL,               -- STRIPE, PAYPAL, CUSTOM
    description VARCHAR(300),
    icon VARCHAR(40),
    enabled BIT(1) NOT NULL DEFAULT 0,
    test_mode BIT(1) NOT NULL DEFAULT 1,
    requires_phone BIT(1) NOT NULL DEFAULT 0,
    available_for VARCHAR(20) NOT NULL DEFAULT 'ALL',   -- ALL, PERSONAL, ORGANIZATION
    currencies VARCHAR(200),                 -- comma-separated; empty = any
    sort_order INT NOT NULL DEFAULT 0,
    config MEDIUMTEXT,                       -- JSON (non-secret settings / custom integration recipe)
    secrets_enc TEXT,                        -- AES-GCM encrypted JSON of API keys
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_payment_gateways PRIMARY KEY (id),
    CONSTRAINT uk_payment_gateways_code UNIQUE (code)
);

ALTER TABLE orders ADD COLUMN gateway_id BIGINT NULL;
ALTER TABLE orders ADD CONSTRAINT fk_orders_gateway FOREIGN KEY (gateway_id) REFERENCES payment_gateways(id);
CREATE INDEX idx_orders_gateway_provider_ref ON orders (gateway_id, provider_reference);

-- ===================== Permission & menu =====================
INSERT INTO permissions (name, display_name, module) VALUES ('payments.manage', 'Manage payment gateways', 'Commerce');
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.name = 'payments.manage' WHERE r.name = 'ADMIN';

INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, 'Payment gateways', 'admin/payment-gateways', 'credit-card', 'Stripe, PayPal, EcoCash and any other gateway', 'payments.manage', 20, 1
FROM section_modules s WHERE s.name = 'Administration';

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname = 'admin/payment-gateways' WHERE r.name = 'ADMIN';
