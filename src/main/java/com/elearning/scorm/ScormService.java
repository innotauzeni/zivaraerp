package com.elearning.scorm;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.util.TransactionUtils;
import com.elearning.course.service.CourseService;
import com.elearning.curriculum.entity.Lesson;
import com.elearning.curriculum.entity.LessonType;
import com.elearning.curriculum.repository.LessonRepository;
import com.elearning.enrollment.dto.EnrollmentDtos;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.enrollment.service.EnrollmentService;
import com.elearning.storage.StorageRouter;
import com.elearning.tenant.TenantContext;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * SCORM 1.2 and 2004: a teacher uploads a package (zip with imsmanifest.xml); its files are unpacked into storage and
 * served through the API (same address as the app, so the package can find the SCORM API the player provides).
 * The learner's progress (the cmi data) is saved, and completing or passing the package completes the lesson.
 */
@Service
public class ScormService {
    private static final Logger log = LoggerFactory.getLogger(ScormService.class);
    private static final long MAX_UNPACKED = 2L * 1024 * 1024 * 1024;
    private static final int MAX_FILES = 20000;
    private static final long TOKEN_SECONDS = 8 * 3600;

    private final ScormPackageRepository packages;
    private final ScormRegistrationRepository registrations;
    private final LessonRepository lessons;
    private final CourseService courseService;
    private final EnrollmentRepository enrollments;
    private final EnrollmentService enrollmentService;
    private final UserRepository users;
    private final StorageRouter storage;
    private final JsonMapper json;
    private final byte[] key;
    @org.springframework.beans.factory.annotation.Autowired
    private com.elearning.xapi.XapiService xapi;

    private static String enc(String s) {
        return java.net.URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    public ScormService(ScormPackageRepository packages, ScormRegistrationRepository registrations, LessonRepository lessons,
                        CourseService courseService, EnrollmentRepository enrollments, EnrollmentService enrollmentService,
                        UserRepository users, StorageRouter storage, JsonMapper json, @Value("${app.jwt.secret}") String secret) {
        this.packages = packages;
        this.registrations = registrations;
        this.lessons = lessons;
        this.courseService = courseService;
        this.enrollments = enrollments;
        this.enrollmentService = enrollmentService;
        this.users = users;
        this.storage = storage;
        this.json = json;
        this.key = ("scorm:" + secret).getBytes(StandardCharsets.UTF_8);
    }

    public record PackageInfo(Long lessonId, String version, String title, String entryHref, int fileCount, long sizeBytes, LocalDateTime uploadedAt) {
    }

    public record Launch(String version, String launchUrl, Map<String, String> cmi, String learnerId, String learnerName, boolean completed,
                         String status, boolean canTrack) {
    }

    public record CommitResult(boolean completed, String status) {
    }

    // ------------------------------------------------------------------ teacher: upload
    @Transactional
    public PackageInfo upload(Long lessonId, String email, MultipartFile file) {
        Lesson lesson = managedLesson(lessonId, email);
        if (file == null || file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a SCORM .zip file");
        Path tmp = null;
        List<String> written = new ArrayList<>();
        try {
            tmp = Files.createTempFile("scorm-", ".zip");
            try (InputStream in = file.getInputStream()) { Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING); }
            try (ZipFile zip = new ZipFile(tmp.toFile())) {
                // SCORM (imsmanifest.xml), xAPI / Tin Can (tincan.xml) or cmi5 (cmi5.xml)
                ZipEntry manifestEntry = find(zip, "imsmanifest.xml");
                String kind = "scorm";
                if (manifestEntry == null) { manifestEntry = find(zip, "cmi5.xml"); kind = "cmi5"; }
                if (manifestEntry == null) { manifestEntry = find(zip, "tincan.xml"); kind = "xapi"; }
                if (manifestEntry == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This zip has no imsmanifest.xml (SCORM), tincan.xml (xAPI) or cmi5.xml (cmi5)");
                String fileName = manifestEntry.getName().replace('\\', '/');
                String root = fileName.substring(0, fileName.lastIndexOf('/') + 1);
                Manifest m;
                try (InputStream in = zip.getInputStream(manifestEntry)) { m = kind.equals("scorm") ? parse(in) : parseXapi(in, kind); }

                String base = storage.route().prefix() + "scorm/" + lessonId + "/" + UUID.randomUUID();
                long total = 0;
                int count = 0;
                for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements(); ) {
                    ZipEntry z = e.nextElement();
                    String n = z.getName().replace('\\', '/');
                    if (z.isDirectory() || !n.startsWith(root)) continue;
                    String rel = safePath(n.substring(root.length()));
                    if (rel == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The package contains an unsafe file path: " + n);
                    if (++count > MAX_FILES) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The package has too many files");
                    Path part = Files.createTempFile("scorm-part-", ".bin");
                    try {
                        long size;
                        try (InputStream in = zip.getInputStream(z)) { size = Files.copy(in, part, StandardCopyOption.REPLACE_EXISTING); }
                        total += size;
                        if (total > MAX_UNPACKED) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The package is larger than 2 GB when unpacked");
                        try (InputStream in = Files.newInputStream(part)) { storage.put(base + "/" + rel, in, size, contentType(rel)); }
                        written.add(base + "/" + rel);
                    } finally {
                        Files.deleteIfExists(part);
                    }
                }
                ScormPackage p = packages.findByLessonId(lessonId).orElse(null);
                String oldBase = p == null ? null : p.getBaseKey();
                if (p == null) { p = new ScormPackage(); p.setLessonId(lessonId); }
                p.setVersion(m.version());
                p.setTitle(m.title());
                p.setEntryHref(m.entry());
                p.setActivityId(m.activityId());
                p.setBaseKey(base);
                p.setFileCount(count);
                p.setSizeBytes(total);
                p.setCreatedAt(LocalDateTime.now());
                packages.save(p);
                lesson.setType(LessonType.SCORM);
                if (oldBase != null) TransactionUtils.afterCommit(() -> deleteFolder(oldBase));
                return info(p);
            }
        } catch (ResponseStatusException e) {
            written.forEach(storage::delete);
            throw e;
        } catch (IOException | RuntimeException e) {
            written.forEach(storage::delete);
            log.warn("SCORM upload failed for lesson {}: {}", lessonId, e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Could not read the package: " + e.getMessage());
        } finally {
            if (tmp != null) try { Files.deleteIfExists(tmp); } catch (IOException ignored) { }
        }
    }

    @Transactional(readOnly = true)
    public PackageInfo info(Long lessonId, String email) {
        managedLesson(lessonId, email);
        return packages.findByLessonId(lessonId).map(this::info).orElse(null);
    }

    @Transactional
    public void remove(Long lessonId, String email) {
        managedLesson(lessonId, email);
        packages.findByLessonId(lessonId).ifPresent(p -> {
            String base = p.getBaseKey();
            packages.delete(p);
            TransactionUtils.afterCommit(() -> deleteFolder(base));
        });
    }

    // ------------------------------------------------------------------ learner: play
    @Transactional
    public Launch launch(Long lessonId, String email) {
        return launch(lessonId, email, null);
    }

    /** Has the learner completed it (used by the player to notice xAPI / cmi5 completion)? */
    @Transactional(readOnly = true)
    public Map<String, Object> status(Long lessonId, String email) {
        User me = users.findByEmail(email).orElseThrow();
        ScormRegistration reg = registrations.findByLessonIdAndUserId(lessonId, me.getId()).orElse(null);
        return Map.of("completed", reg != null && reg.isCompleted(), "status", reg == null || reg.getStatus() == null ? "" : reg.getStatus());
    }

    @Transactional
    public Launch launch(Long lessonId, String email, String apiBase) {
        Lesson lesson = lessons.findById(lessonId).orElseThrow(() -> new ResourceNotFoundException("Lesson not found"));
        Long courseId = lesson.getSection().getCourse().getId();
        boolean manager = courseService.canManage(lesson.getSection().getCourse(), email);
        boolean enrolled = enrollments.findActiveByUserEmailAndCourseId(email, courseId).isPresent();
        if (!manager && !enrolled && !lesson.isPreview()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Enroll in the course to open this lesson");
        ScormPackage p = packages.findByLessonId(lessonId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No SCORM package has been uploaded yet"));
        User me = users.findByEmail(email).orElseThrow();
        ScormRegistration reg = registrations.findByLessonIdAndUserId(lessonId, me.getId()).orElse(null);
        Map<String, String> cmi = new LinkedHashMap<>();
        if (reg != null && reg.getCmiJson() != null) cmi.putAll(json.readValue(reg.getCmiJson(), new TypeReference<Map<String, String>>() {}));
        String token = token(lessonId, me.getId());
        String prefix = TenantContext.isDefault() ? "" : "/t/" + TenantContext.code();
        String url = prefix + "/scorm/" + lessonId + "/" + token + "/" + p.getEntryHref();
        if (("xapi".equals(p.getVersion()) || "cmi5".equals(p.getVersion())) && enrolled) {
            if (apiBase == null || !apiBase.matches("^https?://[^\\s]+$")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The player must say where the API is");
            String base = apiBase.replaceAll("/+$", "") + prefix;
            if (reg == null) { reg = new ScormRegistration(); reg.setLessonId(lessonId); reg.setUserId(me.getId()); }
            if (reg.getRegistrationId() == null) { reg.setRegistrationId(UUID.randomUUID().toString()); reg.setUpdatedAt(LocalDateTime.now()); registrations.save(reg); }
            String xtoken = xapi.token(lessonId, me.getId(), reg.getRegistrationId());
            String sep = url.contains("?") ? "&" : "?";
            if ("cmi5".equals(p.getVersion())) {
                xapi.writeCmi5LaunchData(xapi.verify(xapi.basicAuth(xtoken)), p.getActivityId(), null);
                String actor = "{\"objectType\":\"Agent\",\"account\":{\"homePage\":\"" + base + "\",\"name\":\"" + me.getId() + "\"},\"name\":\"" + me.getFullName().replace("\"", "") + "\"}";
                url += sep + "endpoint=" + enc(base + "/xapi/") + "&fetch=" + enc(base + "/xapi/cmi5/fetch/" + xtoken) + "&actor=" + enc(actor)
                        + "&registration=" + reg.getRegistrationId() + "&activityId=" + enc(p.getActivityId());
            } else {
                String actor = "{\"objectType\":\"Agent\",\"name\":\"" + me.getFullName().replace("\"", "") + "\",\"mbox\":\"mailto:" + me.getEmail() + "\"}";
                url += sep + "endpoint=" + enc(base + "/xapi/") + "&auth=" + enc(xapi.basicAuth(xtoken)) + "&actor=" + enc(actor)
                        + "&registration=" + reg.getRegistrationId() + "&activity_id=" + enc(p.getActivityId());
            }
        }
        return new Launch(p.getVersion(), url, cmi, String.valueOf(me.getId()),
                lastFirst(me.getFullName()), reg != null && reg.isCompleted(), reg == null ? null : reg.getStatus(), enrolled);
    }

    /** Streams one file of the package; the token in the path proves the viewer opened the lesson recently. */
    @Transactional(readOnly = true)
    public Served open(Long lessonId, String token, String path) throws IOException {
        if (!validToken(lessonId, token)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This lesson link has expired; reopen the lesson");
        String rel = safePath(path);
        if (rel == null || rel.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        ScormPackage p = packages.findByLessonId(lessonId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        try {
            return new Served(storage.open(p.getBaseKey() + "/" + rel), contentType(rel));
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    public record Served(InputStream body, String contentType) {
    }

    @Transactional
    public CommitResult commit(Long lessonId, String email, Map<String, Object> body) {
        User me = users.findByEmail(email).orElseThrow();
        Lesson lesson = lessons.findById(lessonId).orElseThrow(() -> new ResourceNotFoundException("Lesson not found"));
        ScormPackage p = packages.findByLessonId(lessonId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Map<String, String> cmi = new LinkedHashMap<>();
        if (body.get("cmi") instanceof Map<?, ?> raw) {
            raw.forEach((k, v) -> { if (k != null && v != null && cmi.size() < 2000) cmi.put(String.valueOf(k), clip(String.valueOf(v), 65000)); });
        }
        String text = json.writeValueAsString(cmi);
        if (text.length() > 4_000_000) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "SCORM data is too large");
        boolean v12 = p.getVersion().startsWith("1.2");
        String status = v12 ? cmi.get("cmi.core.lesson_status")
                : (cmi.get("cmi.success_status") != null && !"unknown".equals(cmi.get("cmi.success_status")) ? cmi.get("cmi.success_status") : cmi.get("cmi.completion_status"));
        boolean completed = v12 ? "completed".equals(status) || "passed".equals(status)
                : "completed".equals(cmi.get("cmi.completion_status")) || "passed".equals(cmi.get("cmi.success_status"));
        String score = v12 ? cmi.get("cmi.core.score.raw") : cmi.get("cmi.score.raw");

        ScormRegistration reg = registrations.findByLessonIdAndUserId(lessonId, me.getId()).orElseGet(() -> {
            ScormRegistration r = new ScormRegistration();
            r.setLessonId(lessonId);
            r.setUserId(me.getId());
            return r;
        });
        boolean newlyCompleted = completed && !reg.isCompleted();
        reg.setCmiJson(text);
        reg.setStatus(status == null ? null : clip(status, 30));
        try { reg.setScoreRaw(score == null || score.isBlank() ? null : new BigDecimal(score.trim())); } catch (NumberFormatException ignored) { }
        reg.setCompleted(reg.isCompleted() || completed);
        reg.setUpdatedAt(LocalDateTime.now());
        registrations.save(reg);
        if (newlyCompleted && enrollments.findActiveByUserEmailAndCourseId(email, lesson.getSection().getCourse().getId()).isPresent()) {
            enrollmentService.updateProgress(lessonId, email, new EnrollmentDtos.ProgressRequest(true, null));
        }
        return new CommitResult(reg.isCompleted(), reg.getStatus());
    }

    // ------------------------------------------------------------------ manifest
    record Manifest(String version, String title, String entry, String activityId) {
        Manifest(String version, String title, String entry) { this(version, title, entry, null); }
    }

    private static ZipEntry find(ZipFile zip, String name) {
        ZipEntry best = null;
        for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements(); ) {
            ZipEntry z = e.nextElement();
            String n = z.getName().replace('\\', '/');
            if (!z.isDirectory() && (n.equals(name) || n.endsWith("/" + name)) && (best == null || n.length() < best.getName().length())) best = z;
        }
        return best;
    }

    /** tincan.xml: the activity with a launch file; cmi5.xml: the first AU with a relative url. */
    static Manifest parseXapi(InputStream in, String kind) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Document doc = f.newDocumentBuilder().parse(in);
            String activity = null, entry = null, title = null;
            if (kind.equals("cmi5")) {
                NodeList aus = doc.getElementsByTagNameNS("*", "au");
                for (int i = 0; i < aus.getLength() && entry == null; i++) {
                    Element au = (Element) aus.item(i);
                    Element url = directChild(au, "url");
                    if (url == null) continue;
                    entry = url.getTextContent().trim();
                    activity = au.getAttribute("id");
                    Element t = directChild(au, "title");
                    title = t == null ? null : t.getTextContent().trim();
                }
            } else {
                NodeList acts = doc.getElementsByTagNameNS("*", "activity");
                for (int i = 0; i < acts.getLength() && entry == null; i++) {
                    Element a = (Element) acts.item(i);
                    Element launch = directChild(a, "launch");
                    if (launch == null) continue;
                    entry = launch.getTextContent().trim();
                    activity = a.getAttribute("id");
                    Element n = directChild(a, "name");
                    title = n == null ? null : n.getTextContent().trim();
                }
            }
            if (entry == null || entry.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The package does not say which file starts it");
            String clean = entry.replace('\\', '/').replaceAll("^/+", "");
            if (clean.contains("..") || clean.matches("^[a-zA-Z][a-zA-Z0-9+.-]*:.*")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The start file must be inside the package");
            if (activity == null || activity.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The package has no activity id");
            return new Manifest(kind, title == null ? null : clip(title, 255), clean, activity);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, kind + ".xml could not be read: " + e.getMessage());
        }
    }

    static Manifest parse(InputStream in) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setXIncludeAware(false);
            f.setExpandEntityReferences(false);
            Document doc = f.newDocumentBuilder().parse(in);
            Element manifest = doc.getDocumentElement();

            String schemaVersion = text(first(manifest, "schemaversion"));
            String raw = schemaVersion == null ? "" : schemaVersion;
            boolean v12 = raw.contains("1.2") || (!raw.contains("2004") && !raw.contains("1.3") && namespaces(manifest).contains("adlcp_rootv1p2"));
            String version = v12 ? "1.2" : "2004";

            Element orgs = first(manifest, "organizations");
            Element org = null;
            if (orgs != null) {
                String def = orgs.getAttribute("default");
                for (Element o : children(orgs, "organization")) {
                    if (org == null) org = o;
                    if (o.getAttribute("identifier").equals(def)) { org = o; break; }
                }
            }
            String title = org == null ? null : text(directChild(org, "title"));
            Element item = org == null ? null : firstLaunchableItem(org);

            Element resources = first(manifest, "resources");
            String resourcesBase = resources == null ? "" : resources.getAttributeNS(XMLConstants.XML_NS_URI, "base");
            Element res = null;
            String params = "";
            if (item != null && resources != null) {
                String ref = item.getAttribute("identifierref");
                for (Element r : children(resources, "resource")) if (r.getAttribute("identifier").equals(ref)) res = r;
                params = item.getAttribute("parameters");
            }
            if (res == null && resources != null) {
                for (Element r : children(resources, "resource")) {
                    String type = r.getAttributeNS("*", "scormtype") + r.getAttribute("adlcp:scormtype") + r.getAttribute("adlcp:scormType")
                            + attrIgnoreNs(r, "scormtype") + attrIgnoreNs(r, "scormType");
                    if (!r.getAttribute("href").isBlank() && (type.toLowerCase().contains("sco") || res == null)) { res = r; if (type.toLowerCase().contains("sco")) break; }
                }
            }
            if (res == null || res.getAttribute("href").isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The manifest does not say which file starts the course");
            String href = (resourcesBase == null ? "" : resourcesBase) + res.getAttributeNS(XMLConstants.XML_NS_URI, "base") + res.getAttribute("href");
            if (params != null && !params.isBlank()) href += (params.startsWith("?") || params.startsWith("#") ? "" : (href.contains("?") ? "&" : "?")) + params;
            String clean = href.replace('\\', '/').replaceAll("^/+", "");
            if (clean.contains("..") || clean.matches("^[a-zA-Z][a-zA-Z0-9+.-]*:.*")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The start file must be inside the package");
            return new Manifest(version, title == null ? null : clip(title.trim(), 255), clean);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "imsmanifest.xml could not be read: " + e.getMessage());
        }
    }

    private static Element firstLaunchableItem(Element parent) {
        for (Element i : children(parent, "item")) {
            if (!i.getAttribute("identifierref").isBlank() && !"false".equalsIgnoreCase(i.getAttribute("isvisible"))) return i;
            Element nested = firstLaunchableItem(i);
            if (nested != null) return nested;
        }
        return null;
    }

    private static String namespaces(Element e) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < e.getAttributes().getLength(); i++) sb.append(e.getAttributes().item(i).getNodeValue()).append(' ');
        return sb.toString();
    }

    private static String attrIgnoreNs(Element e, String local) {
        for (int i = 0; i < e.getAttributes().getLength(); i++) {
            Node a = e.getAttributes().item(i);
            String name = a.getLocalName() != null ? a.getLocalName() : a.getNodeName();
            if (name.endsWith(local)) return a.getNodeValue();
        }
        return "";
    }

    private static Element first(Element root, String local) {
        NodeList list = root.getElementsByTagNameNS("*", local);
        return list.getLength() == 0 ? null : (Element) list.item(0);
    }

    private static Element directChild(Element parent, String local) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element el && local.equals(el.getLocalName())) return el;
        }
        return null;
    }

    private static List<Element> children(Element parent, String local) {
        List<Element> out = new ArrayList<>();
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element el && local.equals(el.getLocalName())) out.add(el);
        }
        return out;
    }

    private static String text(Element e) {
        return e == null ? null : e.getTextContent();
    }

    // ------------------------------------------------------------------ helpers
    private Lesson managedLesson(Long lessonId, String email) {
        Lesson lesson = lessons.findById(lessonId).orElseThrow(() -> new ResourceNotFoundException("Lesson not found"));
        courseService.requireManageable(lesson.getSection().getCourse().getId(), email);
        return lesson;
    }

    private PackageInfo info(ScormPackage p) {
        return new PackageInfo(p.getLessonId(), p.getVersion(), p.getTitle(), p.getEntryHref(), p.getFileCount(), p.getSizeBytes(), p.getCreatedAt());
    }

    private void deleteFolder(String base) {
        try {
            storage.list(base + "/").forEach(storage::delete);
        } catch (IOException | RuntimeException e) {
            log.warn("Could not delete old SCORM files {}: {}", base, e.getMessage());
        }
    }

    /** Normalises a path inside the package; null when it tries to leave it. */
    static String safePath(String p) {
        if (p == null) return null;
        String s = p.replace('\\', '/');
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        int h = s.indexOf('#');
        if (h >= 0) s = s.substring(0, h);
        s = java.net.URLDecoder.decode(s.replace("+", "%2B"), StandardCharsets.UTF_8);
        if (s.startsWith("/") || s.contains("\0") || s.matches("^[a-zA-Z]:.*")) return null;
        List<String> parts = new ArrayList<>();
        for (String seg : s.split("/")) {
            if (seg.isEmpty() || seg.equals(".")) continue;
            if (seg.equals("..")) return null;
            parts.add(seg);
        }
        return String.join("/", parts);
    }

    private String token(Long lessonId, Long userId) {
        long exp = Instant.now().getEpochSecond() + TOKEN_SECONDS;
        String payload = lessonId + "." + userId + "." + exp + "." + TenantContext.code();
        return Base64.getUrlEncoder().withoutPadding().encodeToString((lessonId + "." + userId + "." + exp).getBytes(StandardCharsets.UTF_8))
                + "." + sign(payload);
    }

    private boolean validToken(Long lessonId, String token) {
        try {
            int dot = token.lastIndexOf('.');
            if (dot <= 0) return false;
            String[] parts = new String(Base64.getUrlDecoder().decode(token.substring(0, dot)), StandardCharsets.UTF_8).split("\\.");
            if (parts.length != 3 || !parts[0].equals(String.valueOf(lessonId))) return false;
            if (Long.parseLong(parts[2]) < Instant.now().getEpochSecond()) return false;
            String expected = sign(parts[0] + "." + parts[1] + "." + parts[2] + "." + TenantContext.code());
            return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), token.substring(dot + 1).getBytes(StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            return false;
        }
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8))).substring(0, 32);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String lastFirst(String fullName) {
        if (fullName == null || fullName.isBlank()) return "Learner";
        String[] p = fullName.trim().split("\\s+");
        if (p.length == 1) return p[0];
        return p[p.length - 1] + ", " + String.join(" ", java.util.Arrays.copyOf(p, p.length - 1));
    }

    static String contentType(String path) {
        String p = path.toLowerCase();
        if (p.endsWith(".html") || p.endsWith(".htm")) return "text/html; charset=utf-8";
        if (p.endsWith(".js") || p.endsWith(".mjs")) return "text/javascript; charset=utf-8";
        if (p.endsWith(".css")) return "text/css; charset=utf-8";
        if (p.endsWith(".json")) return "application/json";
        if (p.endsWith(".xml") || p.endsWith(".xsd")) return "application/xml";
        if (p.endsWith(".svg")) return "image/svg+xml";
        if (p.endsWith(".png")) return "image/png";
        if (p.endsWith(".jpg") || p.endsWith(".jpeg")) return "image/jpeg";
        if (p.endsWith(".gif")) return "image/gif";
        if (p.endsWith(".webp")) return "image/webp";
        if (p.endsWith(".mp4")) return "video/mp4";
        if (p.endsWith(".webm")) return "video/webm";
        if (p.endsWith(".mp3")) return "audio/mpeg";
        if (p.endsWith(".wav")) return "audio/wav";
        if (p.endsWith(".ogg")) return "audio/ogg";
        if (p.endsWith(".vtt")) return "text/vtt";
        if (p.endsWith(".woff")) return "font/woff";
        if (p.endsWith(".woff2")) return "font/woff2";
        if (p.endsWith(".ttf")) return "font/ttf";
        if (p.endsWith(".pdf")) return "application/pdf";
        if (p.endsWith(".swf")) return "application/x-shockwave-flash";
        return "application/octet-stream";
    }

    private static String clip(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
