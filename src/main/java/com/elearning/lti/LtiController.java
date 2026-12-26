package com.elearning.lti;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.elearning.integration.core.PublicUrls;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@Tag(name = "LTI 1.3", description = "Zivara as an LTI tool (Moodle, Canvas …) and as a platform launching external tools")
public class LtiController {
    private final LtiToolService tool;
    private final LtiPlatformService platform;
    private final LtiKeys keys;
    private final PublicUrls urls;

    public LtiController(LtiToolService tool, LtiPlatformService platform, LtiKeys keys, PublicUrls urls) {
        this.tool = tool;
        this.platform = platform;
        this.keys = keys;
        this.urls = urls;
    }

    @GetMapping(value = "/lti/jwks", produces = MediaType.APPLICATION_JSON_VALUE)
    public String jwks() { return keys.jwks(); }

    /** The addresses to enter in the LMS (tool) and to give to tool vendors (platform). */
    @GetMapping("/lti/config")
    public Map<String, String> config(HttpServletRequest http) {
        String b = urls.apiBase(http);
        Map<String, String> m = new LinkedHashMap<>();
        m.put("toolLoginUrl", b + "/lti/login");
        m.put("toolLaunchUrl", b + "/lti/launch");
        m.put("toolRedirectUrl", b + "/lti/launch");
        m.put("toolDeepLinkUrl", b + "/lti/launch");
        m.put("jwksUrl", b + "/lti/jwks");
        m.put("platformIssuer", b);
        m.put("platformAuthUrl", b + "/lti/platform/auth");
        m.put("platformJwksUrl", b + "/lti/jwks");
        m.put("xapiEndpoint", b + "/xapi/");
        return m;
    }

    @RequestMapping(value = "/lti/login", method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<Void> login(@RequestParam Map<String, String> params, HttpServletRequest http) {
        return ResponseEntity.status(HttpStatus.FOUND).header("Location", tool.login(params, urls.apiBase(http))).build();
    }

    @PostMapping(value = "/lti/launch", produces = MediaType.TEXT_HTML_VALUE)
    public String launch(@RequestParam("id_token") String idToken, @RequestParam(value = "state", required = false) String state, HttpServletRequest http) {
        LtiToolService.LaunchResult r = tool.launch(idToken, state, urls.apiBase(http), http.getRemoteAddr(), http.getHeader("User-Agent"));
        return redirectPage(r.redirectUrl());
    }

    @GetMapping("/lti/deeplink/courses")
    public List<LtiToolService.DeepLinkCourse> deepLinkCourses(@RequestParam String session) { return tool.deepLinkCourses(session); }

    @PostMapping("/lti/deeplink/respond")
    public Map<String, String> deepLinkRespond(@RequestBody Map<String, Object> body, HttpServletRequest http) {
        @SuppressWarnings("unchecked") List<Number> ids = (List<Number>) body.get("courseIds");
        return tool.deepLinkRespond((String) body.get("session"), ids == null ? List.of() : ids.stream().map(Number::longValue).toList(), urls.apiBase(http));
    }

    @RequestMapping(value = "/lti/platform/auth", method = {RequestMethod.GET, RequestMethod.POST}, produces = MediaType.TEXT_HTML_VALUE)
    public String platformAuth(@RequestParam Map<String, String> params, HttpServletRequest http) {
        Map<String, String> r = new LinkedHashMap<>(platform.authResponse(params, urls.apiBase(http)));
        String action = r.remove("action");
        return autoPost(action, r);
    }

    @PostMapping("/lessons/{lessonId}/lti/launch")
    public LtiPlatformService.LaunchForm lessonLaunch(@PathVariable Long lessonId, Authentication auth, HttpServletRequest http) {
        return platform.launchForm(lessonId, auth.getName(), urls.apiBase(http));
    }

    // ---------- admin
    @GetMapping("/admin/lti/platforms")
    @PreAuthorize("hasAuthority('integrations.manage')")
    public List<LtiToolService.Platform> platforms() { return tool.platforms(); }

    @PostMapping("/admin/lti/platforms")
    @PreAuthorize("hasAuthority('integrations.manage')")
    public LtiToolService.Platform createPlatform(@Valid @RequestBody LtiToolService.PlatformRequest r) { return tool.save(null, r); }

    @PutMapping("/admin/lti/platforms/{id}")
    @PreAuthorize("hasAuthority('integrations.manage')")
    public LtiToolService.Platform updatePlatform(@PathVariable Long id, @Valid @RequestBody LtiToolService.PlatformRequest r) { return tool.save(id, r); }

    @DeleteMapping("/admin/lti/platforms/{id}")
    @PreAuthorize("hasAuthority('integrations.manage')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePlatform(@PathVariable Long id) { tool.delete(id); }

    @GetMapping("/admin/lti/links")
    @PreAuthorize("hasAuthority('integrations.manage')")
    public List<Map<String, Object>> links() { return tool.links(); }

    @GetMapping("/lti/tools")
    public List<Map<String, Object>> toolChoices() {
        return platform.tools().stream().filter(LtiPlatformService.Tool::active).map(t -> Map.<String, Object>of("id", t.id(), "name", t.name())).toList();
    }

    @GetMapping("/admin/lti/tools")
    @PreAuthorize("hasAuthority('integrations.manage')")
    public List<LtiPlatformService.Tool> tools() { return platform.tools(); }

    @PostMapping("/admin/lti/tools")
    @PreAuthorize("hasAuthority('integrations.manage')")
    public LtiPlatformService.Tool createTool(@Valid @RequestBody LtiPlatformService.ToolRequest r) { return platform.save(null, r); }

    @PutMapping("/admin/lti/tools/{id}")
    @PreAuthorize("hasAuthority('integrations.manage')")
    public LtiPlatformService.Tool updateTool(@PathVariable Long id, @Valid @RequestBody LtiPlatformService.ToolRequest r) { return platform.save(id, r); }

    @DeleteMapping("/admin/lti/tools/{id}")
    @PreAuthorize("hasAuthority('integrations.manage')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTool(@PathVariable Long id) { platform.delete(id); }

    // ---------- helpers
    private static String redirectPage(String url) {
        String u = esc(url);
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta http-equiv=\"refresh\" content=\"0;url=" + u + "\"><title>Opening…</title></head>"
                + "<body style=\"font-family:sans-serif;padding:40px\"><p>Opening the course… <a href=\"" + u + "\">Continue</a></p>"
                + "<script>location.replace(" + js(url) + ");</script></body></html>";
    }

    static String autoPost(String action, Map<String, String> fields) {
        StringBuilder f = new StringBuilder();
        fields.forEach((k, v) -> f.append("<input type=\"hidden\" name=\"").append(esc(k)).append("\" value=\"").append(esc(v)).append("\">"));
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>Launching…</title></head><body style=\"font-family:sans-serif;padding:40px\">"
                + "<form id=\"f\" method=\"post\" action=\"" + esc(action) + "\">" + f + "<noscript><button type=\"submit\">Continue</button></noscript></form>"
                + "<script>document.getElementById('f').submit();</script></body></html>";
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String js(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("<", "\\u003c") + "\"";
    }
}
