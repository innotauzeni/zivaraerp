package com.elearning.course.entity;

/** Where a course sits in a learner's journey, from early childhood to tertiary and the workplace. */
public enum EducationLevel {
    /** Early Childhood Development (ECD A/B, pre-school, ages 3–5). */
    ECD,
    /** Infant / lower primary (Grades 1–3). */
    PRIMARY_LOWER,
    /** Junior / upper primary (Grades 4–7). */
    PRIMARY_UPPER,
    /** Secondary: Forms 1–4, O Level, IGCSE. */
    SECONDARY_O,
    /** High school: Forms 5–6, A Level, AS. */
    SECONDARY_A,
    /** College, polytechnic and university. */
    TERTIARY,
    /** Workplace, professional and adult learning. */
    PROFESSIONAL
}
