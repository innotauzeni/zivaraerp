package com.elearning.cart.controller;

import com.elearning.cart.dto.CartDtos.AddToCartRequest;
import com.elearning.cart.dto.CartDtos.CartResponse;
import com.elearning.cart.service.CartService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/cart")
@PreAuthorize("hasAuthority('learning.view')")
public class CartController {
    private final CartService cartService;

    @GetMapping
    /** Pass ?coupon=CODE to preview a discount. */
    public CartResponse get(Authentication auth, @RequestParam(required = false) String coupon) {
        return cartService.get(auth.getName(), coupon);
    }

    /** Price specific courses (buy now) incl. coupon preview: /cart/quote?courseIds=1,2&coupon=CODE */
    @GetMapping("/quote")
    public CartResponse quote(Authentication auth, @RequestParam java.util.List<Long> courseIds,
                              @RequestParam(required = false) String coupon) {
        return cartService.quote(auth.getName(), courseIds, coupon);
    }

    @PostMapping("/items")
    public CartResponse add(Authentication auth, @Valid @RequestBody AddToCartRequest request) {
        return cartService.add(auth.getName(), request.courseId());
    }

    @DeleteMapping("/items/{courseId}")
    public CartResponse remove(Authentication auth, @PathVariable Long courseId) {
        return cartService.remove(auth.getName(), courseId);
    }

    @DeleteMapping
    public ResponseEntity<Void> clear(Authentication auth) {
        cartService.clear(auth.getName());
        return ResponseEntity.noContent().build();
    }
}
