-- ===================== xAPI / cmi5: built-in Learning Record Store =====================
CREATE TABLE xapi_statements (
    id            VARCHAR(36)   PRIMARY KEY,
    user_id       BIGINT        NULL,
    lesson_id     BIGINT        NULL,
    course_id     BIGINT        NULL,
    actor         VARCHAR(255)  NULL,
    verb_id       VARCHAR(255)  NOT NULL,
    verb_display  VARCHAR(120)  NULL,
    object_id     VARCHAR(500)  NULL,
    object_name   VARCHAR(255)  NULL,
    registration  VARCHAR(36)   NULL,
    score_scaled  DECIMAL(6,4)  NULL,
    success       BIT(1)        NULL,
    completion    BIT(1)        NULL,
    source        VARCHAR(20)   NOT NULL DEFAULT 'CONTENT',
    statement_json MEDIUMTEXT   NOT NULL,
    stored_at     DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX idx_xapi_user (user_id, stored_at),
    INDEX idx_xapi_lesson (lesson_id, user_id),
    INDEX idx_xapi_stored (stored_at)
);

CREATE TABLE xapi_state (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    activity_id   VARCHAR(500)  NOT NULL,
    agent_key     VARCHAR(255)  NOT NULL,
    state_id      VARCHAR(255)  NOT NULL,
    registration  VARCHAR(36)   NULL,
    content_type  VARCHAR(100)  NULL,
    document      MEDIUMTEXT    NULL,
    updated_at    DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX idx_xapi_state (agent_key, state_id)
);

-- send Zivara's own learning events (lesson completed, quiz passed, certificate earned …) to an external LRS
CREATE TABLE xapi_forwarding (
    id           BIGINT PRIMARY KEY,
    enabled      BIT(1)        NOT NULL DEFAULT 0,
    endpoint     VARCHAR(300)  NULL,
    username     VARCHAR(200)  NULL,
    password_enc VARCHAR(1000) NULL,
    last_error   VARCHAR(500)  NULL,
    sent_total   BIGINT        NOT NULL DEFAULT 0,
    updated_at   DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
);
INSERT INTO xapi_forwarding (id) VALUES (1);

ALTER TABLE scorm_packages ADD COLUMN activity_id VARCHAR(500) NULL;
ALTER TABLE scorm_registrations ADD COLUMN registration_id VARCHAR(36) NULL;

-- ===================== LTI 1.3 =====================
-- our signing key (published at /lti/jwks)
CREATE TABLE lti_keys (
    kid         VARCHAR(40)   PRIMARY KEY,
    private_enc TEXT          NOT NULL,
    public_jwk  TEXT          NOT NULL,
    created_at  DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
);

-- LMSs that launch Zivara (Zivara is the tool): Moodle, Canvas, Blackboard, Brightspace, Schoology…
CREATE TABLE lti_platforms (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    name           VARCHAR(120)  NOT NULL,
    issuer         VARCHAR(300)  NOT NULL,
    client_id      VARCHAR(200)  NOT NULL,
    deployment_ids VARCHAR(500)  NULL,
    auth_login_url VARCHAR(500)  NOT NULL,
    auth_token_url VARCHAR(500)  NULL,
    jwks_url       VARCHAR(500)  NOT NULL,
    active         BIT(1)        NOT NULL DEFAULT 1,
    last_launch_at DATETIME(6)   NULL,
    created_at     DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_lti_platform UNIQUE (issuer, client_id)
);

-- where to send grades back for a learner launched from an LMS
CREATE TABLE lti_links (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    platform_id      BIGINT        NOT NULL,
    user_id          BIGINT        NOT NULL,
    course_id        BIGINT        NULL,
    sub              VARCHAR(255)  NOT NULL,
    context_id       VARCHAR(255)  NULL,
    resource_link_id VARCHAR(255)  NULL,
    lineitem_url     VARCHAR(500)  NULL,
    last_score       DECIMAL(6,2)  NULL,
    last_sent_at     DATETIME(6)   NULL,
    last_error       VARCHAR(500)  NULL,
    updated_at       DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_lti_link UNIQUE (platform_id, user_id, resource_link_id),
    CONSTRAINT fk_lti_link_platform FOREIGN KEY (platform_id) REFERENCES lti_platforms (id) ON DELETE CASCADE,
    CONSTRAINT fk_lti_link_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

-- external tools Zivara launches inside lessons (Zivara is the platform): Turnitin, H5P.com, Kahoot, publisher content…
CREATE TABLE lti_tools (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    name           VARCHAR(120)  NOT NULL,
    client_id      VARCHAR(80)   NOT NULL,
    deployment_id  VARCHAR(80)   NOT NULL,
    login_url      VARCHAR(500)  NOT NULL,
    launch_url     VARCHAR(500)  NOT NULL,
    redirect_uris  VARCHAR(1500) NOT NULL,
    jwks_url       VARCHAR(500)  NULL,
    custom_params  VARCHAR(1000) NULL,
    send_email     BIT(1)        NOT NULL DEFAULT 1,
    active         BIT(1)        NOT NULL DEFAULT 1,
    created_at     DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_lti_tool_client UNIQUE (client_id)
);

INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, 'LTI & xAPI', 'admin/lti', 'plug', 'Connect Moodle and other LMSs, external tools, and learning records (xAPI)', 'integrations.manage', 25, 1
FROM section_modules s WHERE s.name = 'Administration';
INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname = 'admin/lti' WHERE r.name IN ('ADMIN', 'SYSTEM_OWNER');
