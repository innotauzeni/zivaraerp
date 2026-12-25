package com.elearning.integration.connector;

import com.elearning.category.dto.CategoryRequest;
import com.elearning.category.repository.CategoryRepository;
import com.elearning.category.service.CategoryService;
import com.elearning.course.entity.Course;
import com.elearning.course.repository.CourseRepository;
import com.elearning.enrollment.service.EnrollmentService;
import com.elearning.integration.core.JsonPaths;
import com.elearning.organization.entity.OrgRole;
import com.elearning.organization.service.OrganizationService;
import com.elearning.rbac.repository.RoleRepository;
import com.elearning.user.dto.AccountDtos;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import com.elearning.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/** What a pulled record can become in this platform, and how it is created or updated. */
@Component
@RequiredArgsConstructor
public class PullTargets {
    private final UserService userService;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final CategoryService categoryService;
    private final CategoryRepository categoryRepository;
    private final CourseRepository courseRepository;
    private final EnrollmentService enrollmentService;
    private final OrganizationService organizationService;

    public record Field(String name, String label, boolean required, String hint) {
    }

    public enum Target {
        USER("Users (create or update by email)", List.of(
                new Field("email", "Email", true, "Used to find an existing user"),
                new Field("fullName", "Full name", true, null),
                new Field("phone", "Phone", false, null),
                new Field("headline", "Headline", false, "e.g. Form 4 Blue"),
                new Field("bio", "Bio", false, null),
                new Field("role", "Role", false, "STUDENT (default) or INSTRUCTOR"),
                new Field("password", "Password", false, "Leave empty to generate one"))),
        CATEGORY("Course categories (create or update by name)", List.of(
                new Field("name", "Name", true, "Used to find an existing category"),
                new Field("description", "Description", false, null))),
        ENROLLMENT("Enrollments (give a user access to a course)", List.of(
                new Field("email", "Learner email", true, "The user must exist"),
                new Field("courseId", "Course id", false, "Either courseId or courseSlug"),
                new Field("courseSlug", "Course slug", false, "e.g. zimsec-o-level-mathematics"))),
        ORG_MEMBER("Organisation members (send invitations)", List.of(
                new Field("organizationId", "Organisation id", true, "Tip: use a fixed value"),
                new Field("email", "Email", true, null),
                new Field("role", "Role", false, "MEMBER (default) or ADMIN")));

        private final String label;
        private final List<Field> fields;

        Target(String label, List<Field> fields) {
            this.label = label;
            this.fields = fields;
        }

        public String label() { return label; }
        public List<Field> fields() { return fields; }
    }

    public enum Outcome { CREATED, UPDATED, SKIPPED }

    /** Applies one mapped record. Throws IllegalArgumentException / ResponseStatusException with a readable message on bad data. */
    @Transactional
    public Outcome apply(Target target, JsonNode r) {
        for (Field f : target.fields()) {
            if (f.required() && blank(text(r, f.name()))) throw new IllegalArgumentException(f.label() + " is missing");
        }
        return switch (target) {
            case USER -> user(r);
            case CATEGORY -> category(r);
            case ENROLLMENT -> enrollment(r);
            case ORG_MEMBER -> organizationService.inviteAsSystem(Long.valueOf(text(r, "organizationId").trim()), text(r, "email"),
                    "ADMIN".equalsIgnoreCase(text(r, "role")) ? OrgRole.ADMIN : OrgRole.MEMBER) ? Outcome.CREATED : Outcome.SKIPPED;
        };
    }

    private Outcome user(JsonNode r) {
        String email = text(r, "email").trim().toLowerCase(Locale.ROOT);
        User existing = userRepository.findByEmail(email).orElse(null);
        if (existing != null) {
            existing.setFullName(text(r, "fullName").trim());
            if (!blank(text(r, "phone"))) existing.setPhone(text(r, "phone").trim());
            if (!blank(text(r, "headline"))) existing.setHeadline(text(r, "headline").trim());
            if (!blank(text(r, "bio"))) existing.setBio(text(r, "bio").trim());
            return Outcome.UPDATED;
        }
        String roleName = blank(text(r, "role")) ? "STUDENT" : text(r, "role").trim().toUpperCase(Locale.ROOT);
        Long roleId = roleRepository.findByName(roleName)
                .orElseThrow(() -> new IllegalArgumentException("Unknown role " + roleName)).getId();
        String password = blank(text(r, "password")) ? null : text(r, "password");
        userService.create(new AccountDtos.AdminCreateUserRequest(text(r, "fullName").trim(), email, password, Set.of(roleId), false));
        User created = userRepository.findByEmail(email).orElseThrow();
        if (!blank(text(r, "phone"))) created.setPhone(text(r, "phone").trim());
        if (!blank(text(r, "headline"))) created.setHeadline(text(r, "headline").trim());
        if (!blank(text(r, "bio"))) created.setBio(text(r, "bio").trim());
        return Outcome.CREATED;
    }

    private Outcome category(JsonNode r) {
        String name = text(r, "name").trim();
        String description = blank(text(r, "description")) ? null : text(r, "description").trim();
        var existing = categoryRepository.findFirstByNameIgnoreCase(name);
        if (existing.isPresent()) {
            if (description == null || description.equals(existing.get().getDescription())) return Outcome.SKIPPED;
            categoryService.update(existing.get().getId(), new CategoryRequest(existing.get().getName(), description));
            return Outcome.UPDATED;
        }
        categoryService.create(new CategoryRequest(name, description));
        return Outcome.CREATED;
    }

    private Outcome enrollment(JsonNode r) {
        String email = text(r, "email").trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmail(email).orElseThrow(() -> new IllegalArgumentException("No user with email " + email));
        Course course;
        if (!blank(text(r, "courseId"))) {
            course = courseRepository.findById(Long.valueOf(text(r, "courseId").trim()))
                    .orElseThrow(() -> new IllegalArgumentException("Course " + text(r, "courseId") + " not found"));
        } else if (!blank(text(r, "courseSlug"))) {
            course = courseRepository.findBySlug(text(r, "courseSlug").trim())
                    .orElseThrow(() -> new IllegalArgumentException("Course " + text(r, "courseSlug") + " not found"));
        } else {
            throw new IllegalArgumentException("courseId or courseSlug is required");
        }
        try {
            enrollmentService.grant(course.getId(), user.getId());
            return Outcome.CREATED;
        } catch (ResponseStatusException e) {
            if (e.getStatusCode().value() == 409) return Outcome.SKIPPED; // already enrolled
            throw e;
        }
    }

    private static String text(JsonNode r, String field) {
        return JsonPaths.readText(r, field);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
