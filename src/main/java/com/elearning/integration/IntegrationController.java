package com.elearning.integration;

import com.elearning.integration.connector.ConnectorService;
import com.elearning.integration.connector.ConnectorService.*;
import com.elearning.integration.connector.IntegrationRun;
import com.elearning.integration.connector.MappingEngine;
import com.elearning.integration.webhook.WebhookDelivery;
import com.elearning.integration.webhook.WebhookService;
import com.elearning.integration.webhook.WebhookService.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Webhooks (/webhooks/...) and no-code connectors (/connectors/...). Admin only. */
@RestController
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('integrations.manage')")
public class IntegrationController {
    private final WebhookService webhooks;
    private final ConnectorService connectors;

    // ---------- webhooks ----------

    @GetMapping("/webhooks/events")
    public List<EventInfo> events() { return webhooks.catalog(); }

    @GetMapping("/webhooks/endpoints")
    public List<EndpointResponse> endpoints() { return webhooks.list(); }

    /** Returns the signing secret once; it can be revealed again later. */
    @PostMapping("/webhooks/endpoints")
    public ResponseEntity<SecretResponse> create(@Valid @RequestBody EndpointRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(webhooks.create(r));
    }

    @PutMapping("/webhooks/endpoints/{id}")
    public EndpointResponse update(@PathVariable Long id, @Valid @RequestBody EndpointRequest r) { return webhooks.update(id, r); }

    @DeleteMapping("/webhooks/endpoints/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        webhooks.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/webhooks/endpoints/{id}/secret")
    public SecretResponse secret(@PathVariable Long id) { return webhooks.revealSecret(id); }

    @PostMapping("/webhooks/endpoints/{id}/secret/rotate")
    public SecretResponse rotate(@PathVariable Long id) { return webhooks.rotateSecret(id); }

    @PostMapping("/webhooks/endpoints/{id}/test")
    public DeliveryDetail test(@PathVariable Long id) { return webhooks.sendTest(id); }

    @GetMapping("/webhooks/deliveries")
    public Page<DeliveryResponse> deliveries(@RequestParam(required = false) Long endpointId,
                                             @RequestParam(required = false) WebhookDelivery.Status status,
                                             @RequestParam(required = false) String event, @RequestParam(required = false) String q,
                                             @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return webhooks.deliveries(endpointId, status, event, q, page, size);
    }

    @GetMapping("/webhooks/deliveries/stats")
    public Stats stats() { return webhooks.stats(); }

    @GetMapping("/webhooks/deliveries/{id}")
    public DeliveryDetail delivery(@PathVariable Long id) { return webhooks.detail(id); }

    @PostMapping("/webhooks/deliveries/{id}/resend")
    public DeliveryDetail resend(@PathVariable Long id) { return webhooks.resend(id); }

    // ---------- connectors ----------

    @GetMapping("/connectors/metadata")
    public Metadata metadata() { return connectors.metadata(); }

    @GetMapping("/connectors/connections")
    public List<ConnectionResponse> connections() { return connectors.connections(); }

    @PostMapping("/connectors/connections")
    public ResponseEntity<ConnectionResponse> createConnection(@Valid @RequestBody ConnectionRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(connectors.saveConnection(null, r));
    }

    @PutMapping("/connectors/connections/{id}")
    public ConnectionResponse updateConnection(@PathVariable Long id, @Valid @RequestBody ConnectionRequest r) {
        return connectors.saveConnection(id, r);
    }

    @DeleteMapping("/connectors/connections/{id}")
    public ResponseEntity<Void> deleteConnection(@PathVariable Long id) {
        connectors.deleteConnection(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/connectors/connections/{id}/test")
    public CallResult testConnection(@PathVariable Long id, @RequestParam(required = false) String path) {
        return connectors.testConnection(id, path);
    }

    @GetMapping("/connectors/flows")
    public List<FlowResponse> flows() { return connectors.flows(); }

    @GetMapping("/connectors/flows/{id}")
    public FlowResponse flow(@PathVariable Long id) { return connectors.flow(id); }

    @PostMapping("/connectors/flows")
    public ResponseEntity<FlowResponse> createFlow(@Valid @RequestBody FlowRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(connectors.saveFlow(null, r));
    }

    @PutMapping("/connectors/flows/{id}")
    public FlowResponse updateFlow(@PathVariable Long id, @Valid @RequestBody FlowRequest r) { return connectors.saveFlow(id, r); }

    @DeleteMapping("/connectors/flows/{id}")
    public ResponseEntity<Void> deleteFlow(@PathVariable Long id) {
        connectors.deleteFlow(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/connectors/flows/{id}/test")
    public RunDetail testFlow(@PathVariable Long id) { return connectors.test(id); }

    @PostMapping("/connectors/flows/{id}/run")
    public RunDetail runFlow(@PathVariable Long id) { return connectors.runNow(id); }

    @PostMapping("/connectors/sample")
    public SampleResponse sample(@Valid @RequestBody SampleRequest r) { return connectors.fetchSample(r); }

    @PostMapping("/connectors/preview")
    public PreviewResponse preview(@RequestBody PreviewRequest r) { return connectors.preview(r); }

    @PostMapping("/connectors/automap")
    public List<MappingEngine.Rule> autoMap(@RequestBody AutoMapRequest r) { return connectors.autoMap(r); }

    @GetMapping("/connectors/runs")
    public Page<RunResponse> runs(@RequestParam(required = false) Long flowId, @RequestParam(required = false) IntegrationRun.Status status,
                                  @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return connectors.runs(flowId, status, page, size);
    }

    @GetMapping("/connectors/runs/{id}")
    public RunDetail run(@PathVariable Long id) { return connectors.run(id); }
}
