package com.elearning.coupon.controller;

import com.elearning.coupon.dto.CouponDtos.CouponRequest;
import com.elearning.coupon.dto.CouponDtos.CouponResponse;
import com.elearning.coupon.service.CouponService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** One endpoint set for both roles: admins see/manage every coupon, instructors only their own. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/coupons")
@PreAuthorize("hasAnyAuthority('coupons.manage_own','coupons.manage_all')")
public class CouponController {
    private final CouponService couponService;

    @GetMapping
    public List<CouponResponse> list(Authentication auth) {
        return couponService.list(auth.getName());
    }

    @PostMapping
    public ResponseEntity<CouponResponse> create(Authentication auth, @Valid @RequestBody CouponRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(couponService.create(auth.getName(), request));
    }

    @PutMapping("/{id}")
    public CouponResponse update(@PathVariable Long id, Authentication auth, @Valid @RequestBody CouponRequest request) {
        return couponService.update(id, auth.getName(), request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, Authentication auth) {
        couponService.delete(id, auth.getName());
        return ResponseEntity.noContent().build();
    }
}
