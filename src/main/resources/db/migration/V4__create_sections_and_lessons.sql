CREATE TABLE course_sections (
    id BIGINT NOT NULL AUTO_INCREMENT,
    course_id BIGINT NOT NULL,
    title VARCHAR(150) NOT NULL,
    sort_order INT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_course_sections PRIMARY KEY (id),
    CONSTRAINT fk_course_sections_course FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE
);

CREATE INDEX idx_course_sections_course ON course_sections (course_id, sort_order);

CREATE TABLE lessons (
    id BIGINT NOT NULL AUTO_INCREMENT,
    section_id BIGINT NOT NULL,
    title VARCHAR(150) NOT NULL,
    type VARCHAR(20) NOT NULL,
    content TEXT,
    video_key VARCHAR(255),
    duration_seconds INT NOT NULL DEFAULT 0,
    preview BIT(1) NOT NULL DEFAULT 0,
    sort_order INT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_lessons PRIMARY KEY (id),
    CONSTRAINT fk_lessons_section FOREIGN KEY (section_id) REFERENCES course_sections(id) ON DELETE CASCADE
);

CREATE INDEX idx_lessons_section ON lessons (section_id, sort_order);
