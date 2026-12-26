package com.elearning.curriculum.entity;

public enum LessonType {
    VIDEO,
    ARTICLE,
    /** Multiple-choice quiz (an Assessment of type QUIZ is attached). */
    QUIZ,
    /** A SCORM 1.2 or 2004 package (uploaded zip), played in the course player. */
    SCORM,
    /** An external tool shown inside the lesson: H5P, YouTube, Google Slides/Forms, PhET, GeoGebra … (content = https URL). */
    EMBED,
    /** An external LTI 1.3 tool (Turnitin, H5P.com …) launched with single sign-on (content = tool id). */
    LTI,
    /** An interactive activity built in Zivara: slides, questions, matching, ordering, flashcards (definition in interactive_activities). */
    INTERACTIVE
}
