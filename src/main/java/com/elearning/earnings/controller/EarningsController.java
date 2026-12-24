package com.elearning.earnings.controller;

import com.elearning.earnings.dto.EarningsDtos.*;
import com.elearning.earnings.service.EarningsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class EarningsController {
    private final EarningsService earningsService;

    // ---------- instructor ----------

    @GetMapping("/earnings/me/summary")
    @PreAuthorize("hasAuthority('earnings.view_own')")
    public EarningsSummary summary(Authentication auth) {
        return earningsService.summary(auth.getName());
    }

    @GetMapping("/earnings/me")
    @PreAuthorize("hasAuthority('earnings.view_own')")
    public Page<EarningResponse> list(Authentication auth,
                                      @RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "20") int size) {
        return earningsService.list(auth.getName(), PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
    }

    @GetMapping("/payouts/me")
    @PreAuthorize("hasAuthority('earnings.view_own')")
    public List<PayoutResponse> myPayouts(Authentication auth) {
        return earningsService.myPayouts(auth.getName());
    }

    // ---------- admin ----------

    @GetMapping("/earnings/instructors")
    @PreAuthorize("hasAuthority('payouts.manage')")
    public List<InstructorBalance> balances() {
        return earningsService.balances();
    }

    @GetMapping("/payouts")
    @PreAuthorize("hasAuthority('payouts.manage')")
    public List<PayoutResponse> payouts() {
        return earningsService.allPayouts();
    }

    @PostMapping("/payouts")
    @PreAuthorize("hasAuthority('payouts.manage')")
    public ResponseEntity<PayoutResponse> createPayout(Authentication auth, @Valid @RequestBody PayoutRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(earningsService.createPayout(auth.getName(), request));
    }
}
