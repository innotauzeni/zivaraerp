package com.elearning.xapi;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.tags.Tag;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** xAPI 1.0.3 endpoints used by launched xAPI / cmi5 content (statements, state, cmi5 fetch), plus admin views. */
@RestController
@Tag(name = "xAPI", description = "Learning Record Store for xAPI and cmi5 content, and forwarding to an external LRS")
public class XapiController {
    private final XapiService service;
    private final JsonMapper json;

    public XapiController(XapiService service, JsonMapper json) {
        this.service = service;
        this.json = json;
    }

    private static HttpHeaders v() {
        HttpHeaders h = new HttpHeaders();
        h.set("X-Experience-API-Version", XapiService.VERSION);
        return h;
    }

    @GetMapping("/xapi/about")
    public ResponseEntity<Map<String, Object>> about() {
        return ResponseEntity.ok().headers(v()).body(Map.of("version", List.of("1.0.3", "1.0.2", "1.0.1", "1.0.0")));
    }

    @PostMapping("/xapi/statements")
    public ResponseEntity<List<String>> post(@RequestHeader(value = "Authorization", required = false) String auth, @RequestBody String body) {
        return ResponseEntity.ok().headers(v()).body(service.save(service.require(auth), json.readTree(body), null));
    }

    @PutMapping("/xapi/statements")
    public ResponseEntity<Void> put(@RequestHeader(value = "Authorization", required = false) String auth, @RequestParam String statementId, @RequestBody String body) {
        service.save(service.require(auth), json.readTree(body), statementId);
        return ResponseEntity.noContent().headers(v()).build();
    }

    @GetMapping("/xapi/statements")
    public ResponseEntity<JsonNode> get(@RequestHeader(value = "Authorization", required = false) String auth,
                                        @RequestParam(required = false) String statementId, @RequestParam(required = false) String verb,
                                        @RequestParam(required = false) String activity, @RequestParam(required = false) String registration,
                                        @RequestParam(defaultValue = "100") int limit) {
        return ResponseEntity.ok().headers(v()).body(service.get(service.require(auth), statementId, verb, activity, registration, limit));
    }

    @GetMapping("/xapi/activities/state")
    public ResponseEntity<?> getState(@RequestHeader(value = "Authorization", required = false) String auth, @RequestParam String activityId,
                                      @RequestParam(required = false) String stateId, @RequestParam(required = false) String registration) {
        XapiService.Grant g = service.require(auth);
        if (stateId == null) return ResponseEntity.ok().headers(v()).body(service.stateIds(g, activityId, registration));
        String doc = service.getState(g, activityId, stateId, registration);
        if (doc == null) return ResponseEntity.status(HttpStatus.NOT_FOUND).headers(v()).build();
        return ResponseEntity.ok().headers(v()).contentType(doc.trim().startsWith("{") || doc.trim().startsWith("[") ? MediaType.APPLICATION_JSON : MediaType.TEXT_PLAIN)
                .body(doc.getBytes(StandardCharsets.UTF_8));
    }

    @PutMapping("/xapi/activities/state")
    public ResponseEntity<Void> putState(@RequestHeader(value = "Authorization", required = false) String auth, @RequestParam String activityId,
                                         @RequestParam String stateId, @RequestParam(required = false) String registration,
                                         @RequestHeader(value = "Content-Type", required = false) String type, @RequestBody(required = false) String body) {
        service.putState(service.require(auth), activityId, stateId, registration, type, body, false);
        return ResponseEntity.noContent().headers(v()).build();
    }

    @PostMapping("/xapi/activities/state")
    public ResponseEntity<Void> mergeState(@RequestHeader(value = "Authorization", required = false) String auth, @RequestParam String activityId,
                                           @RequestParam String stateId, @RequestParam(required = false) String registration,
                                           @RequestHeader(value = "Content-Type", required = false) String type, @RequestBody(required = false) String body) {
        service.putState(service.require(auth), activityId, stateId, registration, type, body, true);
        return ResponseEntity.noContent().headers(v()).build();
    }

    @DeleteMapping("/xapi/activities/state")
    public ResponseEntity<Void> deleteState(@RequestHeader(value = "Authorization", required = false) String auth, @RequestParam String activityId,
                                            @RequestParam(required = false) String stateId, @RequestParam(required = false) String registration) {
        service.deleteState(service.require(auth), activityId, stateId, registration);
        return ResponseEntity.noContent().headers(v()).build();
    }

    /** cmi5 "fetch" URL: returns the credentials the AU uses for its xAPI calls. */
    @PostMapping("/xapi/cmi5/fetch/{token}")
    public ResponseEntity<Map<String, String>> fetch(@PathVariable String token) {
        String auth = service.basicAuth(token);
        if (service.verify(auth) == null) return ResponseEntity.ok(Map.of("error-code", "1", "error-text", "The launch has expired"));
        return ResponseEntity.ok(Map.of("auth-token", auth.substring(6)));
    }

    // ---------- admin
    @GetMapping("/admin/xapi/forwarding")
    @PreAuthorize("hasAuthority('integrations.manage')")
    public XapiService.Forwarding forwarding() { return service.forwarding(); }

    @PutMapping("/admin/xapi/forwarding")
    @PreAuthorize("hasAuthority('integrations.manage')")
    public XapiService.Forwarding saveForwarding(@RequestBody Map<String, Object> body) {
        return service.saveForwarding(Boolean.TRUE.equals(body.get("enabled")), (String) body.get("endpoint"), (String) body.get("username"), (String) body.get("password"));
    }

    @GetMapping("/admin/xapi/statements")
    @PreAuthorize("hasAuthority('integrations.manage')")
    public List<XapiService.StatementRow> statements(@RequestParam(required = false) Long userId, @RequestParam(required = false) Long courseId,
                                                     @RequestParam(defaultValue = "100") int limit) {
        return service.recent(userId, courseId, limit);
    }
}
