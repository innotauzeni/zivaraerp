package com.elearning.order.controller;

import com.elearning.order.dto.OrderDtos.CheckoutRequest;
import com.elearning.order.dto.OrderDtos.OrderResponse;
import com.elearning.order.entity.OrderStatus;
import com.elearning.order.service.OrderService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class OrderController {
    private final OrderService orderService;

    @PostMapping("/checkout")
    @PreAuthorize("hasAuthority('learning.view')")
    public ResponseEntity<OrderResponse> checkout(Authentication auth, @Valid @RequestBody CheckoutRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(orderService.checkout(auth.getName(), request));
    }

    @GetMapping("/orders/me")
    @PreAuthorize("hasAuthority('learning.view')")
    public List<OrderResponse> myOrders(Authentication auth) {
        return orderService.myOrders(auth.getName());
    }

    /** Poll this after redirect/mobile prompt; pending orders are re-checked with Paynow. */
    @GetMapping("/orders/{reference}")
    public OrderResponse get(@PathVariable String reference, Authentication auth) {
        return orderService.get(reference, auth.getName());
    }

    @GetMapping("/orders")
    @PreAuthorize("hasAuthority('orders.view')")
    public Page<OrderResponse> all(@RequestParam(required = false) OrderStatus status,
                                   @RequestParam(defaultValue = "0") int page,
                                   @RequestParam(defaultValue = "20") int size) {
        return orderService.all(status, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
    }

    @PostMapping("/orders/{reference}/refund")
    @PreAuthorize("hasAuthority('orders.refund')")
    public OrderResponse refund(@PathVariable String reference) {
        return orderService.refund(reference);
    }

    /** Platform admin: the invoice was paid by bank transfer -> fulfil the order. */
    @PostMapping("/orders/{reference}/confirm-payment")
    @PreAuthorize("hasAuthority('orders.confirm')")
    public OrderResponse confirmInvoice(@PathVariable String reference,
                                        @RequestBody(required = false) java.util.Map<String, String> body) {
        return orderService.confirmInvoice(reference, body == null ? null : body.get("note"));
    }

    /** Paynow server-to-server result URL (public; authenticated by the SHA-512 hash). */
    @PostMapping(value = "/payments/paynow/result", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Void> paynowResult(HttpServletRequest request) {
        Map<String, String> fields = new LinkedHashMap<>(); // keeps Paynow's field order for the hash
        request.getParameterMap().forEach((k, v) -> fields.put(k, v.length > 0 ? v[0] : ""));
        orderService.handlePaynowCallback(fields);
        return ResponseEntity.ok().build();
    }
}
