package com.elearning.interactive;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.service.CourseService;
import com.elearning.curriculum.entity.Lesson;
import com.elearning.curriculum.entity.LessonType;
import com.elearning.curriculum.repository.LessonRepository;
import com.elearning.enrollment.dto.EnrollmentDtos;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.enrollment.service.EnrollmentService;
import com.elearning.storage.FileKind;
import com.elearning.storage.StorageService;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import com.elearning.xapi.XapiService;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Interactive activities that teachers build inside Zivara: content slides, multiple choice, true/false, fill in the blanks,
 * matching, ordering and flashcards. The full definition (with answers) is only sent to people who can edit the course;
 * learners get a version without answers and are graded on the server, so scores can't be faked.
 */
@Service
public class InteractiveService {
    static final Set<String> TYPES = Set.of("content", "mcq", "truefalse", "fillblank", "match", "order", "flashcards");
    static final Set<String> GRADED = Set.of("mcq", "truefalse", "fillblank", "match", "order");
    static final int MAX_SLIDES = 150;
    private static final Pattern BLANK = Pattern.compile("\\[([^\\[\\]]{1,120})]");

    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final LessonRepository lessons;
    private final CourseService courses;
    private final EnrollmentRepository enrollments;
    private final EnrollmentService enrollmentService;
    private final UserRepository users;
    private final StorageService storage;
    private final XapiService xapi;

    public InteractiveService(JdbcTemplate jdbc, JsonMapper json, LessonRepository lessons, CourseService courses, EnrollmentRepository enrollments,
                              EnrollmentService enrollmentService, UserRepository users, StorageService storage, XapiService xapi) {
        this.jdbc = jdbc;
        this.json = json;
        this.lessons = lessons;
        this.courses = courses;
        this.enrollments = enrollments;
        this.enrollmentService = enrollmentService;
        this.users = users;
        this.storage = storage;
        this.xapi = xapi;
    }

    public record Attempt(Long id, BigDecimal scorePercent, int correct, int total, boolean passed, Integer durationSeconds, LocalDateTime createdAt) {
    }

    public record View(Long lessonId, Long courseId, String title, boolean editable, boolean canTrack, JsonNode definition, List<Attempt> attempts, boolean completed) {
    }

    public record SlideResult(String slideId, boolean correct, String explanation, JsonNode correctAnswer, List<Boolean> parts) {
    }

    public record Result(BigDecimal scorePercent, int correct, int total, boolean passed, int passMark, boolean recorded, List<SlideResult> slides) {
    }

    // ------------------------------------------------------------------ read
    @Transactional(readOnly = true)
    public View get(Long lessonId, String email) {
        Lesson lesson = interactiveLesson(lessonId);
        boolean editor = courses.canManage(lesson.getSection().getCourse(), email);
        boolean enrolled = email != null && enrollments.findActiveByUserEmailAndCourseId(email, lesson.getSection().getCourse().getId()).isPresent();
        if (!editor && !enrolled && !lesson.isPreview()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Enroll in the course to open this lesson");
        ObjectNode def = definition(lessonId);
        List<Attempt> attempts = List.of();
        boolean completed = false;
        if (email != null) {
            User me = users.findByEmail(email).orElseThrow();
            attempts = attempts(lessonId, me.getId());
            completed = attempts.stream().anyMatch(Attempt::passed);
        }
        return new View(lessonId, lesson.getSection().getCourse().getId(), lesson.getTitle(), editor, enrolled, editor ? def : forLearner(def), attempts, completed);
    }

    // ------------------------------------------------------------------ edit
    @Transactional
    public View save(Long lessonId, String email, JsonNode body) {
        Lesson lesson = managed(lessonId, email);
        ObjectNode def = validate(body);
        jdbc.update("INSERT INTO interactive_activities (lesson_id, definition) VALUES (?, ?) ON DUPLICATE KEY UPDATE definition = VALUES(definition), updated_at = NOW(6)",
                lessonId, json.writeValueAsString(def));
        int minutes = Math.max(1, (int) Math.ceil(def.path("slides").size() * 0.75));
        if (lesson.getDurationSeconds() == 0) lesson.setDurationSeconds(minutes * 60);
        return get(lessonId, email);
    }

    /** Pictures for slides. Returns the public address to put in the slide. */
    @Transactional(readOnly = true)
    public Map<String, String> media(Long lessonId, String email, MultipartFile file) {
        managed(lessonId, email);
        String key = storage.store("interactive/" + lessonId, file, FileKind.IMAGE);
        return Map.of("key", key, "url", storage.publicUrl(key));
    }

    // ------------------------------------------------------------------ play
    /** Checks one answer without recording anything (the "Check" button). */
    @Transactional(readOnly = true)
    public SlideResult check(Long lessonId, String email, String slideId, JsonNode answer) {
        get(lessonId, email); // access check
        ObjectNode def = definition(lessonId);
        JsonNode slide = slide(def, slideId);
        if (!GRADED.contains(slide.path("type").asString(""))) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This slide has nothing to check");
        return grade(slide, answer, def.path("showAnswers").asBoolean(true));
    }

    /** Grades every question; enrolled learners get the attempt recorded and the lesson completed when they pass. */
    @Transactional
    public Result submit(Long lessonId, String email, JsonNode answers, Integer durationSeconds) {
        View v = get(lessonId, email);
        Lesson lesson = interactiveLesson(lessonId);
        ObjectNode def = definition(lessonId);
        boolean showAnswers = def.path("showAnswers").asBoolean(true);
        int passMark = def.path("passMark").asInt(0);
        List<SlideResult> results = new ArrayList<>();
        int correct = 0, total = 0;
        for (JsonNode s : def.path("slides")) {
            if (!GRADED.contains(s.path("type").asString(""))) continue;
            total++;
            SlideResult r = grade(s, answers == null ? null : answers.get(s.path("id").asString()), showAnswers);
            if (r.correct()) correct++;
            results.add(r);
        }
        BigDecimal pct = total == 0 ? BigDecimal.valueOf(100) : BigDecimal.valueOf(correct * 100.0 / total).setScale(2, RoundingMode.HALF_UP);
        boolean passed = pct.compareTo(BigDecimal.valueOf(passMark)) >= 0;
        boolean recorded = false;
        if (v.canTrack()) {
            User me = users.findByEmail(email).orElseThrow();
            jdbc.update("INSERT INTO interactive_attempts (lesson_id, user_id, score_percent, correct, total, passed, answers_json, duration_seconds) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    lessonId, me.getId(), pct, correct, total, passed, answers == null ? null : clip(json.writeValueAsString(answers), 200_000),
                    durationSeconds == null ? null : Math.max(0, Math.min(durationSeconds, 86_400)));
            recorded = true;
            if (passed) enrollmentService.updateProgress(lessonId, email, new EnrollmentDtos.ProgressRequest(true, null));
            xapi.recordResult(me.getId(), me.getEmail(), me.getFullName(), lesson.getSection().getCourse().getId(), lessonId, lesson.getTitle(),
                    pct.doubleValue() / 100.0, passed);
        }
        return new Result(pct, correct, total, passed, passMark, recorded, results);
    }

    // ------------------------------------------------------------------ export
    /** A SCORM 1.2 package of this activity, to use in Moodle or any other LMS. */
    @Transactional(readOnly = true)
    public byte[] exportScorm(Long lessonId, String email) {
        Lesson lesson = managed(lessonId, email);
        ObjectNode def = definition(lessonId).deepCopy();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            int n = 0;
            for (JsonNode s : def.path("slides")) {
                String key = s.path("imageKey").asString(null);
                if (key == null || key.isBlank()) continue;
                try (InputStream in = storage.open(key)) {
                    String name = "media/" + (++n) + key.substring(Math.max(key.lastIndexOf('.'), 0)).toLowerCase(Locale.ROOT);
                    zip.putNextEntry(new ZipEntry(name));
                    in.transferTo(zip);
                    zip.closeEntry();
                    ((ObjectNode) s).put("imageUrl", name);
                } catch (IOException e) {
                    // keep the online address
                }
            }
            String title = lesson.getTitle();
            put(zip, "imsmanifest.xml", ScormPlayerTemplate.manifest("zivara-ia-" + lessonId, title));
            put(zip, "index.html", ScormPlayerTemplate.player(title, json.writeValueAsString(def)));
        } catch (IOException e) {
            throw new IllegalStateException("Could not build the package", e);
        }
        return out.toByteArray();
    }

    // ------------------------------------------------------------------ grading
    SlideResult grade(JsonNode slide, JsonNode answer, boolean reveal) {
        String type = slide.path("type").asString("");
        String id = slide.path("id").asString();
        String explanation = text(slide.path("explanation"));
        switch (type) {
            case "mcq" -> {
                Set<Integer> right = new HashSet<>();
                ArrayNode opts = (ArrayNode) slide.path("options");
                for (int i = 0; i < opts.size(); i++) if (opts.get(i).path("correct").asBoolean(false)) right.add(i);
                Set<Integer> given = new HashSet<>();
                if (answer != null && answer.isArray()) answer.forEach(a -> { if (a.isNumber()) given.add(a.asInt()); });
                else if (answer != null && answer.isNumber()) given.add(answer.asInt());
                ArrayNode correctIdx = json.createArrayNode();
                right.stream().sorted().forEach(correctIdx::add);
                return new SlideResult(id, given.equals(right), explanation, reveal ? correctIdx : null, null);
            }
            case "truefalse" -> {
                boolean right = slide.path("answer").asBoolean(true);
                boolean ok = answer != null && answer.isBoolean() && answer.asBoolean() == right;
                return new SlideResult(id, ok, explanation, reveal ? json.getNodeFactory().booleanNode(right) : null, null);
            }
            case "fillblank" -> {
                List<List<String>> blanks = blanks(slide.path("text").asString(""));
                boolean cs = slide.path("caseSensitive").asBoolean(false);
                List<Boolean> parts = new ArrayList<>();
                for (int i = 0; i < blanks.size(); i++) {
                    String given = answer != null && answer.isArray() && answer.size() > i ? answer.get(i).asString("") : "";
                    String g = norm(given, cs);
                    parts.add(blanks.get(i).stream().anyMatch(alt -> norm(alt, cs).equals(g)));
                }
                ArrayNode correctWords = json.createArrayNode();
                blanks.forEach(b -> correctWords.add(b.get(0)));
                return new SlideResult(id, !parts.isEmpty() && parts.stream().allMatch(Boolean::booleanValue), explanation, reveal ? correctWords : null, parts);
            }
            case "match" -> {
                ArrayNode pairs = (ArrayNode) slide.path("pairs");
                List<Boolean> parts = new ArrayList<>();
                ArrayNode rights = json.createArrayNode();
                for (int i = 0; i < pairs.size(); i++) {
                    String right = pairs.get(i).path("right").asString("");
                    rights.add(right);
                    String given = answer != null && answer.isArray() && answer.size() > i ? answer.get(i).asString("") : "";
                    parts.add(right.equals(given));
                }
                return new SlideResult(id, parts.stream().allMatch(Boolean::booleanValue), explanation, reveal ? rights : null, parts);
            }
            case "order" -> {
                ArrayNode items = (ArrayNode) slide.path("items");
                List<Boolean> parts = new ArrayList<>();
                for (int i = 0; i < items.size(); i++) {
                    String given = answer != null && answer.isArray() && answer.size() > i ? answer.get(i).asString("") : "";
                    parts.add(items.get(i).asString("").equals(given));
                }
                return new SlideResult(id, parts.stream().allMatch(Boolean::booleanValue), explanation, reveal ? items : null, parts);
            }
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown slide type");
        }
    }

    /** The definition without answers or explanations; matching and ordering come shuffled. */
    ObjectNode forLearner(ObjectNode def) {
        ObjectNode out = def.deepCopy();
        for (JsonNode n : out.path("slides")) {
            ObjectNode s = (ObjectNode) n;
            s.remove("explanation");
            switch (s.path("type").asString("")) {
                case "mcq" -> {
                    int right = 0;
                    for (JsonNode o : s.path("options")) { if (o.path("correct").asBoolean(false)) right++; ((ObjectNode) o).remove("correct"); }
                    s.put("multiple", right > 1);
                }
                case "truefalse" -> s.remove("answer");
                case "fillblank" -> {
                    String text = s.path("text").asString("");
                    ArrayNode parts = s.putArray("parts");
                    Matcher m = BLANK.matcher(text);
                    int last = 0, count = 0;
                    while (m.find()) { parts.add(text.substring(last, m.start())); parts.addNull(); last = m.end(); count++; }
                    parts.add(text.substring(last));
                    s.put("blankCount", count);
                    s.remove("text");
                }
                case "match" -> {
                    ArrayNode lefts = json.createArrayNode(), rights = json.createArrayNode();
                    List<String> r = new ArrayList<>();
                    for (JsonNode p : s.path("pairs")) { lefts.add(p.path("left").asString("")); r.add(p.path("right").asString("")); }
                    Collections.shuffle(r);
                    r.forEach(rights::add);
                    s.set("lefts", lefts);
                    s.set("rights", rights);
                    s.remove("pairs");
                }
                case "order" -> {
                    List<String> items = new ArrayList<>();
                    s.path("items").forEach(i -> items.add(i.asString("")));
                    List<String> shuffled = new ArrayList<>(items);
                    for (int k = 0; k < 5 && shuffled.equals(items) && items.size() > 1; k++) Collections.shuffle(shuffled);
                    ArrayNode a = s.putArray("items");
                    shuffled.forEach(a::add);
                }
                default -> { }
            }
        }
        return out;
    }

    ObjectNode validate(JsonNode body) {
        if (body == null || !body.isObject()) throw bad("The activity must be a JSON object");
        ObjectNode def = json.createObjectNode();
        int passMark = body.path("passMark").asInt(70);
        if (passMark < 0 || passMark > 100) throw bad("Pass mark must be between 0 and 100");
        def.put("passMark", passMark);
        def.put("showAnswers", body.path("showAnswers").asBoolean(true));
        def.put("intro", clip(text(body.path("intro")), 2000));
        JsonNode slides = body.path("slides");
        if (!slides.isArray() || slides.isEmpty()) throw bad("Add at least one slide");
        if (slides.size() > MAX_SLIDES) throw bad("An activity can have at most " + MAX_SLIDES + " slides");
        ArrayNode out = def.putArray("slides");
        Set<String> ids = new HashSet<>();
        int n = 0;
        for (JsonNode s : slides) {
            n++;
            String type = s.path("type").asString("");
            if (!TYPES.contains(type)) throw bad("Slide " + n + ": unknown type");
            ObjectNode o = out.addObject();
            String id = s.path("id").asString("");
            if (!id.matches("^[A-Za-z0-9_-]{1,40}$") || !ids.add(id)) { id = UUID.randomUUID().toString().substring(0, 8); ids.add(id); }
            o.put("id", id);
            o.put("type", type);
            o.put("title", clip(text(s.path("title")), 200));
            String img = text(s.path("imageUrl"));
            if (!img.isBlank()) {
                if (!img.matches("^(https?://|/)[^\\s<>\"]{1,1000}$")) throw bad("Slide " + n + ": the picture address is not valid");
                o.put("imageUrl", img);
                String key = text(s.path("imageKey"));
                if (!key.isBlank() && key.matches("^[A-Za-z0-9/_.-]{1,300}$")) o.put("imageKey", key);
            }
            String video = text(s.path("videoUrl"));
            if (!video.isBlank()) {
                if (!video.matches("^https://[^\\s<>\"]{1,1000}$")) throw bad("Slide " + n + ": the video must be an https:// link");
                o.put("videoUrl", video);
            }
            if (s.hasNonNull("explanation")) o.put("explanation", clip(text(s.path("explanation")), 2000));
            switch (type) {
                case "content" -> {
                    String body2 = clip(text(s.path("body")), 20_000);
                    if (body2.isBlank() && img.isBlank() && video.isBlank() && o.path("title").asString().isBlank()) throw bad("Slide " + n + " is empty");
                    o.put("body", body2);
                }
                case "mcq" -> {
                    o.put("question", required(s.path("question"), n, "question", 1000));
                    ArrayNode opts = o.putArray("options");
                    int right = 0;
                    for (JsonNode op : s.path("options")) {
                        String t = clip(text(op.path("text")), 300);
                        if (t.isBlank()) continue;
                        boolean c = op.path("correct").asBoolean(false);
                        if (c) right++;
                        opts.addObject().put("text", t).put("correct", c);
                    }
                    if (opts.size() < 2) throw bad("Slide " + n + ": give at least two answers");
                    if (opts.size() > 10) throw bad("Slide " + n + ": at most ten answers");
                    if (right == 0) throw bad("Slide " + n + ": tick the correct answer");
                }
                case "truefalse" -> {
                    o.put("statement", required(s.path("statement"), n, "statement", 1000));
                    o.put("answer", s.path("answer").asBoolean(true));
                }
                case "fillblank" -> {
                    String t = required(s.path("text"), n, "sentence", 3000);
                    if (blanks(t).isEmpty()) throw bad("Slide " + n + ": put the missing words in [square brackets], e.g. The capital is [Harare]");
                    if (blanks(t).size() > 20) throw bad("Slide " + n + ": at most 20 blanks");
                    o.put("text", t);
                    o.put("caseSensitive", s.path("caseSensitive").asBoolean(false));
                }
                case "match" -> {
                    ArrayNode pairs = o.putArray("pairs");
                    Set<String> rights = new HashSet<>();
                    for (JsonNode p : s.path("pairs")) {
                        String l = clip(text(p.path("left")), 300), r = clip(text(p.path("right")), 300);
                        if (l.isBlank() && r.isBlank()) continue;
                        if (l.isBlank() || r.isBlank()) throw bad("Slide " + n + ": every pair needs both sides");
                        if (!rights.add(r)) throw bad("Slide " + n + ": each right-hand answer must be different");
                        pairs.addObject().put("left", l).put("right", r);
                    }
                    if (pairs.size() < 2 || pairs.size() > 12) throw bad("Slide " + n + ": matching needs 2 to 12 pairs");
                    o.put("prompt", clip(text(s.path("prompt")), 500));
                }
                case "order" -> {
                    ArrayNode items = o.putArray("items");
                    Set<String> seen = new HashSet<>();
                    for (JsonNode i : s.path("items")) {
                        String t = clip(text(i), 300);
                        if (t.isBlank()) continue;
                        if (!seen.add(t)) throw bad("Slide " + n + ": each step must be different");
                        items.add(t);
                    }
                    if (items.size() < 2 || items.size() > 12) throw bad("Slide " + n + ": ordering needs 2 to 12 steps");
                    o.put("prompt", clip(text(s.path("prompt")), 500));
                }
                case "flashcards" -> {
                    ArrayNode cards = o.putArray("cards");
                    for (JsonNode c : s.path("cards")) {
                        String f = clip(text(c.path("front")), 500), b = clip(text(c.path("back")), 1000);
                        if (f.isBlank() && b.isBlank()) continue;
                        cards.addObject().put("front", f).put("back", b);
                    }
                    if (cards.isEmpty() || cards.size() > 50) throw bad("Slide " + n + ": flashcards need 1 to 50 cards");
                }
                default -> { }
            }
        }
        return def;
    }

    // ------------------------------------------------------------------ helpers
    private ObjectNode definition(Long lessonId) {
        String s = jdbc.query("SELECT definition FROM interactive_activities WHERE lesson_id = ?", rs -> rs.next() ? rs.getString(1) : null, lessonId);
        if (s == null) {
            ObjectNode empty = json.createObjectNode();
            empty.put("passMark", 70).put("showAnswers", true).put("intro", "");
            empty.putArray("slides");
            return empty;
        }
        return (ObjectNode) json.readTree(s);
    }

    private List<Attempt> attempts(Long lessonId, Long userId) {
        return jdbc.query("SELECT id, score_percent, correct, total, passed, duration_seconds, created_at FROM interactive_attempts WHERE lesson_id = ? AND user_id = ? ORDER BY id DESC LIMIT 20",
                (rs, i) -> new Attempt(rs.getLong(1), rs.getBigDecimal(2), rs.getInt(3), rs.getInt(4), rs.getBoolean(5), (Integer) rs.getObject(6, Integer.class),
                        rs.getTimestamp(7).toLocalDateTime()), lessonId, userId);
    }

    private JsonNode slide(ObjectNode def, String slideId) {
        for (JsonNode s : def.path("slides")) if (s.path("id").asString("").equals(slideId)) return s;
        throw new ResourceNotFoundException("Slide not found");
    }

    private Lesson interactiveLesson(Long lessonId) {
        Lesson l = lessons.findById(lessonId).orElseThrow(() -> new ResourceNotFoundException("Lesson not found"));
        if (l.getType() != LessonType.INTERACTIVE) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This lesson is not an interactive activity");
        return l;
    }

    private Lesson managed(Long lessonId, String email) {
        Lesson l = interactiveLesson(lessonId);
        courses.requireManageable(l.getSection().getCourse().getId(), email);
        return l;
    }

    static List<List<String>> blanks(String text) {
        List<List<String>> out = new ArrayList<>();
        Matcher m = BLANK.matcher(text);
        while (m.find()) {
            List<String> alts = new ArrayList<>();
            for (String a : m.group(1).split("\\|")) if (!a.isBlank()) alts.add(a.trim());
            if (!alts.isEmpty()) out.add(alts);
        }
        return out;
    }

    private static String norm(String s, boolean caseSensitive) {
        String t = s == null ? "" : s.trim().replaceAll("\\s+", " ");
        return caseSensitive ? t : t.toLowerCase(Locale.ROOT);
    }

    private String required(JsonNode n, int slide, String what, int max) {
        String t = clip(text(n), max);
        if (t.isBlank()) throw bad("Slide " + slide + ": write the " + what);
        return t;
    }

    private static String text(JsonNode n) { return n == null || n.isNull() || n.isMissingNode() ? "" : n.asString("").trim(); }
    private static String clip(String s, int max) { return s == null ? "" : s.length() > max ? s.substring(0, max) : s; }
    private static ResponseStatusException bad(String m) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, m); }

    private static void put(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

}
