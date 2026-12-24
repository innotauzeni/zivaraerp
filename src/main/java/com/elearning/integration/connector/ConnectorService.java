package com.elearning.integration.connector;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.util.Paging;
import com.elearning.integration.connector.IntegrationConnection.AuthType;
import com.elearning.integration.connector.IntegrationFlow.BodyMode;
import com.elearning.integration.connector.IntegrationFlow.Direction;
import com.elearning.integration.connector.MappingEngine.Rule;
import com.elearning.integration.core.JsonPaths;
import com.elearning.integration.core.OutboundHttp;
import com.elearning.integration.core.SecretBox;
import com.elearning.integration.webhook.ListenerRegistry;
import com.elearning.integration.webhook.WebhookEvent;
import com.elearning.integration.webhook.WebhookService;
import com.elearning.integration.webhook.Webhooks.IntegrationEvent;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;

/** No-code connectors: saved connections, PUSH flows run on events, PULL flows run on a schedule. */
@Slf4j
@Service
public class ConnectorService {
    private static final Set<String> METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE");
    private static final int MAX_PULL_RECORDS = 5000;

    private final ConnectionRepository connections;
    private final FlowRepository flows;
    private final RunRepository runs;
    private final PullTargets targets;
    private final WebhookService webhookService;
    private final ListenerRegistry listeners;
    private final SecretBox secrets;
    private final OutboundHttp http;
    private final JsonMapper mapper;
    private final TransactionTemplate tx;
    private final ThreadPoolTaskExecutor executor;

    public ConnectorService(ConnectionRepository connections, FlowRepository flows, RunRepository runs, PullTargets targets,
                            WebhookService webhookService, ListenerRegistry listeners, SecretBox secrets, OutboundHttp http,
                            JsonMapper mapper, TransactionTemplate tx, @Qualifier("integrationExecutor") ThreadPoolTaskExecutor executor) {
        this.connections = connections;
        this.flows = flows;
        this.runs = runs;
        this.targets = targets;
        this.webhookService = webhookService;
        this.listeners = listeners;
        this.secrets = secrets;
        this.http = http;
        this.mapper = mapper;
        this.tx = tx;
        this.executor = executor;
    }

    // ---------- DTOs ----------

    public record ConnectionRequest(@NotBlank @Size(max = 150) String name, @NotBlank @Size(max = 1000) String baseUrl,
                                    @NotNull AuthType authType, @Size(max = 150) String authKeyName, @Size(max = 200) String authUsername,
                                    /** null = keep the stored secret */ String authSecret, Map<String, String> defaultHeaders, Boolean active) {
    }

    public record ConnectionResponse(Long id, String name, String baseUrl, AuthType authType, String authKeyName, String authUsername,
                                     String secretPreview, Map<String, String> defaultHeaders, boolean active, long flowCount,
                                     LocalDateTime createdAt) {
    }

    public record FlowRequest(@NotNull Long connectionId, @NotBlank @Size(max = 150) String name, @NotNull Direction direction,
                              String eventType, String httpMethod, @Size(max = 1000) String path, BodyMode bodyMode, List<Rule> mapping,
                              String filterField, String filterValue, String recordsPath, String targetEntity, Integer scheduleMinutes,
                              String sampleJson, Boolean active) {
    }

    public record FlowResponse(Long id, Long connectionId, String connectionName, String name, Direction direction, String eventType,
                               String httpMethod, String path, BodyMode bodyMode, List<Rule> mapping, String filterField,
                               String filterValue, String recordsPath, String targetEntity, Integer scheduleMinutes, JsonNode sample,
                               boolean active, LocalDateTime lastRunAt, String lastStatus, LocalDateTime nextRunAt, LocalDateTime createdAt) {
    }

    public record CallResult(boolean ok, int status, long durationMs, String error, String url, JsonNode json, String body,
                             List<String> arrayPaths) {
    }

    public record SampleRequest(@NotNull Long connectionId, String httpMethod, String path, String recordsPath) {
    }

    public record SampleResponse(CallResult call, JsonNode firstRecord, int recordCount, Map<String, String> fields) {
    }

    public record PreviewRequest(Direction direction, String eventType, String path, BodyMode bodyMode, List<Rule> mapping,
                                 String targetEntity, JsonNode sample) {
    }

    public record PreviewResponse(JsonNode source, JsonNode output, String renderedPath, List<String> warnings, List<String> missingRequired) {
    }

    public record AutoMapRequest(List<String> targetFields, List<String> sourcePaths) {
    }

    public record RunResponse(Long id, Long flowId, String flowName, IntegrationRun.Trigger trigger, IntegrationRun.Status status,
                              String requestMethod, String requestUrl, Integer responseStatus, int recordsTotal, int recordsOk,
                              int recordsFailed, String error, Long durationMs, LocalDateTime createdAt) {
    }

    public record RunDetail(RunResponse run, String requestBody, String responseBody, List<JsonNode> preview) {
    }

    public record TargetInfo(String name, String label, List<PullTargets.Field> fields) {
    }

    public record Metadata(List<TargetInfo> targets, List<String> transforms, List<String> authTypes, List<String> methods,
                           List<String> bodyModes) {
    }

    public Metadata metadata() {
        return new Metadata(
                Arrays.stream(PullTargets.Target.values()).map(t -> new TargetInfo(t.name(), t.label(), t.fields())).toList(),
                Arrays.stream(MappingEngine.Transform.values()).map(Enum::name).toList(),
                Arrays.stream(AuthType.values()).map(Enum::name).toList(),
                List.of("POST", "PUT", "PATCH", "GET", "DELETE"),
                Arrays.stream(BodyMode.values()).map(Enum::name).toList());
    }

    // ---------- connections ----------

    @Transactional(readOnly = true)
    public List<ConnectionResponse> connections() {
        return connections.findAllByOrderByNameAsc().stream().map(this::toResponse).toList();
    }

    @Transactional
    public ConnectionResponse saveConnection(Long id, ConnectionRequest r) {
        IntegrationConnection c = id == null ? new IntegrationConnection() : findConnection(id);
        String url = r.baseUrl().trim();
        if (!url.matches("(?i)^https?://.+")) throw bad("Base URL must start with http:// or https://");
        c.setName(r.name().trim());
        c.setBaseUrl(url.replaceAll("/+$", ""));
        c.setAuthType(r.authType());
        c.setAuthKeyName(blankToNull(r.authKeyName()));
        c.setAuthUsername(blankToNull(r.authUsername()));
        if (r.authSecret() != null) c.setAuthSecretEnc(r.authSecret().isEmpty() ? null : secrets.encrypt(r.authSecret()));
        c.setDefaultHeaders(r.defaultHeaders() == null || r.defaultHeaders().isEmpty() ? null : mapper.writeValueAsString(r.defaultHeaders()));
        if (r.active() != null) c.setActive(r.active());
        connections.save(c);
        afterChange();
        return toResponse(c);
    }

    @Transactional
    public void deleteConnection(Long id) {
        connections.delete(findConnection(id));
        afterChange();
    }

    /** Calls base URL + path with the connection's auth (GET by default) to check it works. */
    public CallResult testConnection(Long id, String path) {
        IntegrationConnection c = tx.execute(s -> findConnection(id));
        return call(c, "GET", path, null);
    }

    private ConnectionResponse toResponse(IntegrationConnection c) {
        String preview;
        try { preview = SecretBox.mask(secrets.decrypt(c.getAuthSecretEnc())); } catch (RuntimeException e) { preview = "unreadable"; }
        return new ConnectionResponse(c.getId(), c.getName(), c.getBaseUrl(), c.getAuthType(), c.getAuthKeyName(), c.getAuthUsername(),
                preview, headers(c.getDefaultHeaders()), c.isActive(), c.getId() == null ? 0 : flows.countByConnectionId(c.getId()),
                c.getCreatedAt());
    }

    private IntegrationConnection findConnection(Long id) {
        return connections.findById(id).orElseThrow(() -> new ResourceNotFoundException("Connection not found"));
    }

    // ---------- flows ----------

    @Transactional(readOnly = true)
    public List<FlowResponse> flows() {
        return flows.findAllByOrderByCreatedAtDesc().stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public FlowResponse flow(Long id) {
        return toResponse(findFlow(id));
    }

    @Transactional
    public FlowResponse saveFlow(Long id, FlowRequest r) {
        IntegrationFlow f = id == null ? new IntegrationFlow() : findFlow(id);
        f.setConnection(findConnection(r.connectionId()));
        f.setName(r.name().trim());
        f.setDirection(r.direction());
        String method = r.httpMethod() == null ? (r.direction() == Direction.PULL ? "GET" : "POST") : r.httpMethod().toUpperCase(Locale.ROOT);
        if (!METHODS.contains(method)) throw bad("Unsupported HTTP method " + method);
        f.setHttpMethod(method);
        f.setPath(blankToNull(r.path()));
        f.setMapping(r.mapping() == null ? null : mapper.writeValueAsString(r.mapping()));
        f.setFilterField(blankToNull(r.filterField()));
        f.setFilterValue(r.filterValue());
        if (r.active() != null) f.setActive(r.active());
        if (r.direction() == Direction.PUSH) {
            if (r.eventType() == null || !WebhookEvent.isValidSubscription(r.eventType())) throw bad("Choose the event that triggers this flow");
            f.setEventType(r.eventType());
            f.setBodyMode(r.bodyMode() == null ? BodyMode.MAPPED : r.bodyMode());
            f.setTargetEntity(null);
            f.setScheduleMinutes(null);
            f.setNextRunAt(null);
            f.setRecordsPath(null);
        } else {
            try { PullTargets.Target.valueOf(r.targetEntity()); } catch (RuntimeException e) { throw bad("Choose what the records become"); }
            f.setTargetEntity(r.targetEntity());
            f.setEventType(null);
            f.setBodyMode(BodyMode.NONE);
            f.setRecordsPath(blankToNull(r.recordsPath()));
            Integer every = r.scheduleMinutes() == null || r.scheduleMinutes() <= 0 ? null : Math.max(5, r.scheduleMinutes());
            f.setScheduleMinutes(every);
            f.setNextRunAt(every == null ? null : LocalDateTime.now().plusMinutes(every));
            if (r.sampleJson() != null) f.setSampleJson(r.sampleJson().isBlank() ? null : r.sampleJson());
        }
        flows.save(f);
        afterChange();
        return toResponse(f);
    }

    @Transactional
    public void deleteFlow(Long id) {
        flows.delete(findFlow(id));
        afterChange();
    }

    private IntegrationFlow findFlow(Long id) {
        return flows.findById(id).orElseThrow(() -> new ResourceNotFoundException("Flow not found"));
    }

    private FlowResponse toResponse(IntegrationFlow f) {
        return new FlowResponse(f.getId(), f.getConnection().getId(), f.getConnection().getName(), f.getName(), f.getDirection(),
                f.getEventType(), f.getHttpMethod(), f.getPath(), f.getBodyMode(), rules(f.getMapping()), f.getFilterField(),
                f.getFilterValue(), f.getRecordsPath(), f.getTargetEntity(), f.getScheduleMinutes(), sampleOf(f), f.isActive(),
                f.getLastRunAt(), f.getLastStatus(), f.getNextRunAt(), f.getCreatedAt());
    }

    /** PUSH: the event's sample envelope. PULL: the stored sample record. */
    private JsonNode sampleOf(IntegrationFlow f) {
        if (f.getDirection() == Direction.PUSH) return eventSample(f.getEventType());
        return parse(f.getSampleJson());
    }

    private JsonNode eventSample(String event) {
        if (event == null) return null;
        return webhookService.info(WebhookEvent.ALL.equals(event) ? WebhookEvent.Ping.name() : event).samplePayload();
    }

    // ---------- designer helpers ----------

    /** Calls the other system (PULL designer) and shows the response, array candidates and the first record's fields. */
    public SampleResponse fetchSample(SampleRequest r) {
        IntegrationConnection c = tx.execute(s -> findConnection(r.connectionId()));
        CallResult res = call(c, r.httpMethod() == null ? "GET" : r.httpMethod(), r.path(), null);
        JsonNode records = res.json() == null ? null : JsonPaths.read(res.json(), blankToNull(r.recordsPath()));
        JsonNode first = records == null ? null : records.isArray() ? (records.isEmpty() ? null : records.get(0)) : records;
        int count = records == null ? 0 : records.isArray() ? records.size() : 1;
        return new SampleResponse(res, first, count, first == null ? Map.of() : JsonPaths.flatten(first));
    }

    public PreviewResponse preview(PreviewRequest r) {
        JsonNode source = r.sample() != null && !r.sample().isNull() ? r.sample()
                : r.direction() == Direction.PUSH ? eventSample(r.eventType()) : null;
        if (source == null) source = mapper.createObjectNode();
        JsonNode output;
        List<String> warnings = new ArrayList<>();
        BodyMode mode = r.direction() == Direction.PULL ? BodyMode.MAPPED : (r.bodyMode() == null ? BodyMode.MAPPED : r.bodyMode());
        switch (mode) {
            case ENVELOPE -> output = source;
            case DOCUMENT -> output = source.path("document");
            case NONE -> output = mapper.nullNode();
            default -> {
                MappingEngine.Result m = MappingEngine.apply(r.mapping(), source);
                output = m.output();
                warnings.addAll(m.warnings());
            }
        }
        List<String> missing = new ArrayList<>();
        if (r.direction() == Direction.PULL && r.targetEntity() != null) {
            try {
                for (PullTargets.Field f : PullTargets.Target.valueOf(r.targetEntity()).fields()) {
                    String v = JsonPaths.readText(output, f.name());
                    if (f.required() && (v == null || v.isBlank())) missing.add(f.label());
                }
            } catch (IllegalArgumentException ignored) { }
        }
        return new PreviewResponse(source, output, r.direction() == Direction.PUSH ? JsonPaths.render(r.path(), source) : r.path(),
                warnings, missing);
    }

    public List<Rule> autoMap(AutoMapRequest r) {
        return MappingEngine.autoMap(r.targetFields() == null ? List.of() : r.targetFields(),
                r.sourcePaths() == null ? List.of() : r.sourcePaths());
    }

    // ---------- running ----------

    /** Dispatcher entry: every active PUSH flow for this event. */
    public void runPush(IntegrationEvent e) {
        List<Long> ids = tx.execute(s -> flows.pushTargets(e.event().name()).stream().map(IntegrationFlow::getId).toList());
        if (ids == null) return;
        for (Long id : ids) {
            try {
                executePush(id, e.envelope(), IntegrationRun.Trigger.EVENT);
            } catch (RuntimeException ex) {
                log.warn("Flow {} failed on {}: {}", id, e.event(), ex.getMessage());
            }
        }
    }

    /** "Test" button: PUSH sends the event's sample for real; PULL is a dry run (nothing is saved). */
    public RunDetail test(Long flowId) {
        IntegrationFlow f = tx.execute(s -> { IntegrationFlow x = findFlow(flowId); x.getConnection().getName(); return x; });
        if (f.getDirection() == Direction.PUSH) {
            JsonNode sample = eventSample(f.getEventType());
            return executePush(flowId, (ObjectNode) sample, IntegrationRun.Trigger.TEST);
        }
        return executePull(flowId, IntegrationRun.Trigger.TEST, true);
    }

    /** "Run now" for PULL flows (writes data). */
    public RunDetail runNow(Long flowId) {
        return executePull(flowId, IntegrationRun.Trigger.MANUAL, false);
    }

    private record FlowSnapshot(Long id, String name, IntegrationConnection connection, String method, String path, BodyMode mode,
                                List<Rule> rules, String filterField, String filterValue, String recordsPath, String target) {
    }

    private FlowSnapshot snapshot(Long id) {
        return tx.execute(s -> {
            IntegrationFlow f = findFlow(id);
            IntegrationConnection c = f.getConnection();
            c.getName();
            return new FlowSnapshot(f.getId(), f.getName(), c, f.getHttpMethod(), f.getPath(), f.getBodyMode(), rules(f.getMapping()),
                    f.getFilterField(), f.getFilterValue(), f.getRecordsPath(), f.getTargetEntity());
        });
    }

    private RunDetail executePush(Long flowId, ObjectNode envelope, IntegrationRun.Trigger trigger) {
        FlowSnapshot f = snapshot(flowId);
        IntegrationRun run = new IntegrationRun();
        run.setTriggerType(trigger);
        if (f.filterField() != null && trigger == IntegrationRun.Trigger.EVENT) {
            String actual = JsonPaths.readText(envelope, f.filterField());
            if (!Objects.equals(actual == null ? "" : actual, f.filterValue() == null ? "" : f.filterValue())) {
                return null; // filtered out: not logged, to keep history readable
            }
        }
        String body = switch (f.mode()) {
            case ENVELOPE -> envelope.toString();
            case DOCUMENT -> envelope.path("document").toString();
            case NONE -> null;
            case MAPPED -> {
                MappingEngine.Result m = MappingEngine.apply(f.rules(), envelope);
                if (!m.warnings().isEmpty()) run.setError(clip("Mapping: " + String.join("; ", m.warnings()), 2000));
                yield m.output().toString();
            }
        };
        String path = JsonPaths.render(f.path(), envelope);
        CallResult res = call(f.connection(), f.method(), path, "GET".equals(f.method()) ? null : body);
        run.setRequestMethod(f.method());
        run.setRequestUrl(clip(res.url(), 2000));
        run.setRequestBody(body);
        run.setResponseStatus(res.status() == 0 ? null : res.status());
        run.setResponseBody(OutboundHttp.truncate(res.body()));
        run.setDurationMs(res.durationMs());
        run.setRecordsTotal(1);
        run.setRecordsOk(res.ok() ? 1 : 0);
        run.setRecordsFailed(res.ok() ? 0 : 1);
        run.setStatus(res.ok() ? IntegrationRun.Status.SUCCESS : IntegrationRun.Status.FAILED);
        if (!res.ok()) run.setError(clip((res.error() != null ? res.error() : "HTTP " + res.status())
                + (run.getError() == null ? "" : " · " + run.getError()), 2000));
        return save(flowId, run, List.of());
    }

    private RunDetail executePull(Long flowId, IntegrationRun.Trigger trigger, boolean dryRun) {
        FlowSnapshot f = snapshot(flowId);
        IntegrationRun run = new IntegrationRun();
        run.setTriggerType(trigger);
        CallResult res = call(f.connection(), f.method(), f.path(), null);
        run.setRequestMethod(f.method());
        run.setRequestUrl(clip(res.url(), 2000));
        run.setResponseStatus(res.status() == 0 ? null : res.status());
        run.setResponseBody(OutboundHttp.truncate(res.body()));
        run.setDurationMs(res.durationMs());
        List<JsonNode> preview = new ArrayList<>();
        if (!res.ok() || res.json() == null) {
            run.setStatus(IntegrationRun.Status.FAILED);
            run.setError(res.error() != null ? res.error() : res.ok() ? "The response is not JSON" : "HTTP " + res.status());
            return save(flowId, run, preview);
        }
        JsonNode recordsNode = JsonPaths.read(res.json(), f.recordsPath());
        List<JsonNode> records = new ArrayList<>();
        if (recordsNode != null && recordsNode.isArray()) recordsNode.values().forEach(records::add);
        else if (recordsNode != null && recordsNode.isObject()) records.add(recordsNode);
        if (records.size() > MAX_PULL_RECORDS) records = records.subList(0, MAX_PULL_RECORDS);
        PullTargets.Target target = PullTargets.Target.valueOf(f.target());
        int ok = 0, failed = 0;
        List<String> errors = new ArrayList<>();
        for (int i = 0; i < records.size(); i++) {
            MappingEngine.Result m = MappingEngine.apply(f.rules(), records.get(i));
            if (dryRun) {
                if (preview.size() < 20) preview.add(m.output());
                ok++;
                continue;
            }
            try {
                targets.apply(target, m.output());
                ok++;
            } catch (RuntimeException e) {
                failed++;
                if (errors.size() < 10) errors.add("Record " + (i + 1) + ": " + readable(e));
            }
        }
        run.setRecordsTotal(records.size());
        run.setRecordsOk(ok);
        run.setRecordsFailed(failed);
        run.setStatus(failed == 0 ? IntegrationRun.Status.SUCCESS : ok == 0 ? IntegrationRun.Status.FAILED : IntegrationRun.Status.PARTIAL);
        if (records.isEmpty()) run.setError("No records found" + (f.recordsPath() == null ? "" : " at \"" + f.recordsPath() + "\""));
        if (!errors.isEmpty()) run.setError(clip(String.join("\n", errors), 2000));
        if (dryRun) run.setRequestBody("(dry run: nothing was saved)");
        return save(flowId, run, preview);
    }

    private RunDetail save(Long flowId, IntegrationRun run, List<JsonNode> preview) {
        IntegrationRun saved = tx.execute(s -> {
            IntegrationFlow f = findFlow(flowId);
            run.setFlow(f);
            f.setLastRunAt(LocalDateTime.now());
            f.setLastStatus(run.getStatus().name());
            return runs.save(run);
        });
        return new RunDetail(toRun(saved, saved.getFlow().getId(), saved.getFlow().getName()), saved.getRequestBody(), saved.getResponseBody(), preview);
    }

    /** Every minute: PULL flows whose schedule is due. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 45_000)
    public void runDuePulls() {
        try {
            List<Long> due = tx.execute(s -> {
                List<Long> ids = flows.duePulls(LocalDateTime.now());
                flows.findAllById(ids).forEach(f -> f.setNextRunAt(LocalDateTime.now().plusMinutes(f.getScheduleMinutes())));
                return ids;
            });
            if (due != null) due.forEach(id -> executor.execute(() -> {
                try { executePull(id, IntegrationRun.Trigger.SCHEDULE, false); }
                catch (RuntimeException e) { log.warn("Scheduled pull {} failed: {}", id, e.getMessage()); }
            }));
        } catch (RuntimeException e) {
            log.warn("Pull scheduler failed: {}", e.getMessage());
        }
    }

    // ---------- run history ----------

    @Transactional(readOnly = true)
    public Page<RunResponse> runs(Long flowId, IntegrationRun.Status status, int page, int size) {
        return runs.search(flowId, status, Paging.of(page, size)).map(r -> toRun(r, r.getFlow().getId(), r.getFlow().getName()));
    }

    @Transactional(readOnly = true)
    public RunDetail run(Long id) {
        IntegrationRun r = runs.findById(id).orElseThrow(() -> new ResourceNotFoundException("Run not found"));
        return new RunDetail(toRun(r, r.getFlow().getId(), r.getFlow().getName()), r.getRequestBody(), r.getResponseBody(), List.of());
    }

    private static RunResponse toRun(IntegrationRun r, Long flowId, String flowName) {
        return new RunResponse(r.getId(), flowId, flowName, r.getTriggerType(), r.getStatus(), r.getRequestMethod(), r.getRequestUrl(),
                r.getResponseStatus(), r.getRecordsTotal(), r.getRecordsOk(), r.getRecordsFailed(), r.getError(), r.getDurationMs(),
                r.getCreatedAt());
    }

    // ---------- HTTP ----------

    private CallResult call(IntegrationConnection c, String method, String path, String body) {
        String url = url(c, path);
        Map<String, String> h = new LinkedHashMap<>(headers(c.getDefaultHeaders()));
        h.putIfAbsent("Accept", "application/json");
        if (body != null) h.putIfAbsent("Content-Type", "application/json");
        String secret = c.getAuthSecretEnc() == null ? null : secrets.decrypt(c.getAuthSecretEnc());
        switch (c.getAuthType()) {
            case API_KEY_HEADER -> h.put(c.getAuthKeyName() == null ? "X-API-Key" : c.getAuthKeyName(), nz(secret));
            case BEARER -> h.put("Authorization", "Bearer " + nz(secret));
            case BASIC -> h.put("Authorization", "Basic " + Base64.getEncoder()
                    .encodeToString((nz(c.getAuthUsername()) + ":" + nz(secret)).getBytes(StandardCharsets.UTF_8)));
            case API_KEY_QUERY -> url += (url.contains("?") ? "&" : "?") + URLEncoder.encode(c.getAuthKeyName() == null ? "api_key" : c.getAuthKeyName(),
                    StandardCharsets.UTF_8) + "=" + URLEncoder.encode(nz(secret), StandardCharsets.UTF_8);
            case NONE -> { }
        }
        OutboundHttp.Result res = http.send(method, url, h, body);
        JsonNode json = parse(res.body());
        String shownUrl = c.getAuthType() == AuthType.API_KEY_QUERY ? url.replaceAll("(?<=[?&]" + java.util.regex.Pattern.quote(
                c.getAuthKeyName() == null ? "api_key" : c.getAuthKeyName()) + "=)[^&]*", "••••") : url;
        return new CallResult(res.ok(), res.status(), res.durationMs(), res.error(), shownUrl, json, OutboundHttp.truncate(res.body()),
                json == null ? List.of() : JsonPaths.arrayPaths(json));
    }

    static String url(IntegrationConnection c, String path) {
        if (path == null || path.isBlank()) return c.getBaseUrl();
        String p = path.trim();
        if (p.matches("(?i)^https?://.*")) return p;
        return c.getBaseUrl() + (p.startsWith("/") || p.startsWith("?") ? p : "/" + p);
    }

    // ---------- helpers ----------

    private void afterChange() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() { listeners.refresh(); }
            });
        } else {
            listeners.refresh();
        }
    }

    private List<Rule> rules(String json) {
        if (json == null || json.isBlank()) return List.of();
        try { return mapper.readValue(json, new TypeReference<List<Rule>>() {}); } catch (RuntimeException e) { return List.of(); }
    }

    private Map<String, String> headers(String json) {
        if (json == null || json.isBlank()) return new LinkedHashMap<>();
        try { return mapper.readValue(json, new TypeReference<LinkedHashMap<String, String>>() {}); } catch (RuntimeException e) { return new LinkedHashMap<>(); }
    }

    private JsonNode parse(String s) {
        if (s == null || s.isBlank()) return null;
        String t = s.charAt(0) == '\uFEFF' ? s.substring(1) : s;
        try { return mapper.readTree(t); } catch (RuntimeException e) { return null; }
    }

    private static String readable(RuntimeException e) {
        if (e instanceof ResponseStatusException r && r.getReason() != null) return r.getReason();
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    private static ResponseStatusException bad(String msg) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static String clip(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
