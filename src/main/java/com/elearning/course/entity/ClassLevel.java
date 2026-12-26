package com.elearning.course.entity;

/** Zimbabwean class levels (ECD A/B, Grade 1–7, Form 1–6) plus tertiary and professional, each within a stage. */
public enum ClassLevel {
    ECD_A("ECD A", EducationLevel.ECD), ECD_B("ECD B", EducationLevel.ECD),
    GRADE_1("Grade 1", EducationLevel.PRIMARY_LOWER), GRADE_2("Grade 2", EducationLevel.PRIMARY_LOWER), GRADE_3("Grade 3", EducationLevel.PRIMARY_LOWER),
    GRADE_4("Grade 4", EducationLevel.PRIMARY_UPPER), GRADE_5("Grade 5", EducationLevel.PRIMARY_UPPER), GRADE_6("Grade 6", EducationLevel.PRIMARY_UPPER),
    GRADE_7("Grade 7", EducationLevel.PRIMARY_UPPER),
    FORM_1("Form 1", EducationLevel.SECONDARY_O), FORM_2("Form 2", EducationLevel.SECONDARY_O), FORM_3("Form 3", EducationLevel.SECONDARY_O),
    FORM_4("Form 4", EducationLevel.SECONDARY_O), FORM_5("Form 5 (Lower Six)", EducationLevel.SECONDARY_A), FORM_6("Form 6 (Upper Six)", EducationLevel.SECONDARY_A),
    TERTIARY("College / university", EducationLevel.TERTIARY), PROFESSIONAL("Professional", EducationLevel.PROFESSIONAL);

    private final String label;
    private final EducationLevel stage;

    ClassLevel(String label, EducationLevel stage) {
        this.label = label;
        this.stage = stage;
    }

    public String label() { return label; }
    public EducationLevel stage() { return stage; }

    public static ClassLevel parse(String v) {
        if (v == null || v.isBlank()) return null;
        try {
            return valueOf(v.trim().toUpperCase().replace(' ', '_'));
        } catch (IllegalArgumentException e) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Unknown class level: " + v);
        }
    }

    public static String labelOf(String v) {
        try { return v == null ? "" : valueOf(v).label; } catch (IllegalArgumentException e) { return v; }
    }
}
