-- ===================== Webhooks =====================
CREATE TABLE webhook_endpoints (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(150) NOT NULL,
    url VARCHAR(1000) NOT NULL,
    event_type VARCHAR(80) NOT NULL,          -- one event name, or * for every event
    company_id BIGINT,                         -- only events of this organisation (NULL = all)
    secret_enc VARCHAR(500) NOT NULL,
    custom_headers TEXT,                       -- JSON object of extra headers
    description VARCHAR(500),
    active BIT(1) NOT NULL DEFAULT 1,
    last_delivery_at DATETIME(6),
    last_status VARCHAR(20),
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_webhook_endpoints PRIMARY KEY (id),
    CONSTRAINT fk_webhook_endpoints_company FOREIGN KEY (company_id) REFERENCES organizations(id) ON DELETE CASCADE
);

CREATE TABLE webhook_deliveries (
    id BIGINT NOT NULL AUTO_INCREMENT,
    endpoint_id BIGINT NOT NULL,
    event_type VARCHAR(80) NOT NULL,
    document_type VARCHAR(40) NOT NULL,
    document_id VARCHAR(64),
    company_id BIGINT,
    payload MEDIUMTEXT NOT NULL,
    status VARCHAR(20) NOT NULL,               -- PENDING, SUCCESS, RETRYING, FAILED
    attempts INT NOT NULL DEFAULT 0,
    response_status INT,
    response_body TEXT,
    error VARCHAR(1000),
    duration_ms BIGINT,
    next_attempt_at DATETIME(6),
    delivered_at DATETIME(6),
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_webhook_deliveries PRIMARY KEY (id),
    CONSTRAINT fk_webhook_deliveries_endpoint FOREIGN KEY (endpoint_id) REFERENCES webhook_endpoints(id) ON DELETE CASCADE
);
CREATE INDEX idx_webhook_deliveries_retry ON webhook_deliveries (status, next_attempt_at);
CREATE INDEX idx_webhook_deliveries_endpoint ON webhook_deliveries (endpoint_id, created_at);
CREATE INDEX idx_webhook_deliveries_created ON webhook_deliveries (created_at);

-- ===================== Integration connectors =====================
CREATE TABLE integration_connections (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(150) NOT NULL,
    base_url VARCHAR(1000) NOT NULL,
    auth_type VARCHAR(30) NOT NULL,            -- NONE, API_KEY_HEADER, API_KEY_QUERY, BEARER, BASIC
    auth_key_name VARCHAR(150),
    auth_username VARCHAR(200),
    auth_secret_enc VARCHAR(2000),
    default_headers TEXT,
    active BIT(1) NOT NULL DEFAULT 1,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_integration_connections PRIMARY KEY (id)
);

CREATE TABLE integration_flows (
    id BIGINT NOT NULL AUTO_INCREMENT,
    connection_id BIGINT NOT NULL,
    name VARCHAR(150) NOT NULL,
    direction VARCHAR(10) NOT NULL,            -- PUSH (send on event) or PULL (fetch on schedule)
    event_type VARCHAR(80),
    http_method VARCHAR(10) NOT NULL,
    path VARCHAR(1000),
    body_mode VARCHAR(20) NOT NULL,            -- MAPPED, ENVELOPE, DOCUMENT, NONE
    mapping TEXT,                              -- JSON array of mapping rules
    filter_field VARCHAR(200),
    filter_value VARCHAR(500),
    records_path VARCHAR(300),
    target_entity VARCHAR(40),
    schedule_minutes INT,
    sample_json MEDIUMTEXT,                    -- last fetched sample (PULL), used by the mapper
    active BIT(1) NOT NULL DEFAULT 1,
    last_run_at DATETIME(6),
    last_status VARCHAR(20),
    next_run_at DATETIME(6),
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_integration_flows PRIMARY KEY (id),
    CONSTRAINT fk_integration_flows_connection FOREIGN KEY (connection_id) REFERENCES integration_connections(id) ON DELETE CASCADE
);
CREATE INDEX idx_integration_flows_due ON integration_flows (direction, active, next_run_at);

CREATE TABLE integration_runs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    flow_id BIGINT NOT NULL,
    trigger_type VARCHAR(20) NOT NULL,         -- EVENT, SCHEDULE, MANUAL, TEST
    status VARCHAR(20) NOT NULL,               -- SUCCESS, PARTIAL, FAILED, SKIPPED
    request_method VARCHAR(10),
    request_url VARCHAR(2000),
    request_body MEDIUMTEXT,
    response_status INT,
    response_body MEDIUMTEXT,
    records_total INT NOT NULL DEFAULT 0,
    records_ok INT NOT NULL DEFAULT 0,
    records_failed INT NOT NULL DEFAULT 0,
    error VARCHAR(2000),
    duration_ms BIGINT,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_integration_runs PRIMARY KEY (id),
    CONSTRAINT fk_integration_runs_flow FOREIGN KEY (flow_id) REFERENCES integration_flows(id) ON DELETE CASCADE
);
CREATE INDEX idx_integration_runs_flow ON integration_runs (flow_id, created_at);
CREATE INDEX idx_integration_runs_created ON integration_runs (created_at);

-- ===================== Permission & menu =====================
INSERT INTO permissions (name, display_name, module) VALUES ('integrations.manage', 'Manage webhooks & integrations', 'Integrations');
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.name = 'integrations.manage' WHERE r.name = 'ADMIN';

INSERT INTO section_modules (name, color, sort_order, status) VALUES ('Integrations', '#10b981', 5, 1);

INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, v.name, v.slugname, v.icon, v.description, 'integrations.manage', v.sort_order, 1
FROM section_modules s JOIN (
    SELECT 'Webhooks' AS name, 'integrations/webhooks' AS slugname, 'webhook' AS icon, 'Send events to other systems' AS description, 1 AS sort_order
    UNION ALL SELECT 'Delivery logs', 'integrations/deliveries', 'scroll-text', 'Every webhook call and its response', 2
    UNION ALL SELECT 'Connectors', 'integrations/connectors', 'plug', 'No-code push & pull integrations', 3
    UNION ALL SELECT 'Run history', 'integrations/runs', 'history', 'Connector runs and results', 4
) v ON s.name = 'Integrations';

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname LIKE 'integrations/%' WHERE r.name = 'ADMIN';
