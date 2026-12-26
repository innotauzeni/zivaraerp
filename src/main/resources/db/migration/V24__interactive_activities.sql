-- Interactive activities built inside Zivara (slides + questions), graded on the server.
CREATE TABLE interactive_activities (
    lesson_id   BIGINT       PRIMARY KEY,
    definition  MEDIUMTEXT   NOT NULL,
    updated_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_ia_lesson FOREIGN KEY (lesson_id) REFERENCES lessons (id) ON DELETE CASCADE
);

CREATE TABLE interactive_attempts (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    lesson_id        BIGINT        NOT NULL,
    user_id          BIGINT        NOT NULL,
    score_percent    DECIMAL(5,2)  NOT NULL,
    correct          INT           NOT NULL,
    total            INT           NOT NULL,
    passed           BIT(1)        NOT NULL,
    answers_json     MEDIUMTEXT    NULL,
    duration_seconds INT           NULL,
    created_at       DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_iatt_lesson FOREIGN KEY (lesson_id) REFERENCES lessons (id) ON DELETE CASCADE,
    CONSTRAINT fk_iatt_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_iatt_lesson_user (lesson_id, user_id, created_at)
);
