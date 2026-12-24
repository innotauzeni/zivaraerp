package com.elearning.payment.gateway;

import com.elearning.payment.gateway.PaymentGatewayService.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.*;

@RestController
@RequiredArgsConstructor
public class PaymentGatewayController {
    private final PaymentGatewayService service;

    /** Checkout "Pay with" options for the signed-in buyer. */
    @GetMapping("/payments/options")
    public List<PaymentOption> options(@RequestParam(defaultValue = "false") boolean organization) {
        return service.options(organization);
    }

    /** Public: called by the payment provider. Raw body is needed for signature checks. */
    @PostMapping("/payments/gateways/{code}/webhook")
    public ResponseEntity<String> webhook(@PathVariable String code, HttpServletRequest request) throws java.io.IOException {
        String body = new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        Map<String, String> headers = new LinkedHashMap<>();
        for (String name : Collections.list(request.getHeaderNames())) headers.put(name, request.getHeader(name));
        service.webhook(code, headers, body);
        return ResponseEntity.ok("ok");
    }

    /** Public: hosts the OPPWA card widget (ZimSwitch, Visa, Mastercard) for a pending order. */
    @GetMapping(value = "/payments/gateways/{code}/pay", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> pay(@PathVariable String code, @RequestParam String checkoutId, @RequestParam String reference,
                                      @RequestParam(required = false) String integrity) {
        try {
            return ResponseEntity.ok(service.paymentPage(code, checkoutId, reference, integrity));
        } catch (RuntimeException e) {
            String msg = e instanceof org.springframework.web.server.ResponseStatusException r && r.getReason() != null ? r.getReason() : "This payment link is not valid.";
            return ResponseEntity.status(HttpStatus.NOT_FOUND).contentType(org.springframework.http.MediaType.TEXT_HTML)
                    .body("<!doctype html><meta charset=utf-8><title>Payment</title><body style=\"font-family:sans-serif;padding:40px\"><h2>Payment link unavailable</h2><p>"
                            + msg.replace("<", "&lt;") + "</p></body>");
        }
    }

    // ---------- admin ----------

    @GetMapping("/admin/payment-gateways")
    @PreAuthorize("hasAuthority('payments.manage')")
    public List<GatewayResponse> list() { return service.list(); }

    @GetMapping("/admin/payment-gateways/presets")
    @PreAuthorize("hasAuthority('payments.manage')")
    public List<GatewayPresets.Preset> presets() { return service.presets(); }

    @PostMapping("/admin/payment-gateways")
    @PreAuthorize("hasAuthority('payments.manage')")
    public ResponseEntity<GatewayResponse> create(@Valid @RequestBody GatewayRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(r));
    }

    @PutMapping("/admin/payment-gateways/{id}")
    @PreAuthorize("hasAuthority('payments.manage')")
    public GatewayResponse update(@PathVariable Long id, @Valid @RequestBody GatewayRequest r) { return service.update(id, r); }

    @DeleteMapping("/admin/payment-gateways/{id}")
    @PreAuthorize("hasAuthority('payments.manage')")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/admin/payment-gateways/{id}/test")
    @PreAuthorize("hasAuthority('payments.manage')")
    public TestResponse test(@PathVariable Long id, @RequestBody(required = false) TestRequest r) { return service.test(id, r); }
}
