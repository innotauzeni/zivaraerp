package com.elearning.auth.controller;

import com.elearning.auth.dto.AuthResponse;
import com.elearning.auth.dto.LoginRequest;
import com.elearning.auth.dto.RefreshRequest;
import com.elearning.auth.service.AuthService;
import com.elearning.user.dto.RegisterRequest;
import com.elearning.user.dto.UserResponse;
import com.elearning.user.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/auth")
public class AuthController {
    private final AuthService authService;
    private final com.elearning.auth.service.PasswordResetService passwordResets;
    private final UserService userService;

    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        try {
            // Two simultaneous sign-ins of the same account can deadlock in MySQL (user row + refresh token FK);
            // the transaction is rolled back cleanly, so it is safe to simply try again.
            for (int attempt = 1; ; attempt++) {
                try {
                    AuthResponse response = authService.login(request, http.getRemoteAddr(), http.getHeader("User-Agent"));
                    return ResponseEntity.ok(response);
                } catch (org.springframework.dao.PessimisticLockingFailureException deadlock) {
                    if (attempt >= 3) throw deadlock;
                    try { Thread.sleep(40L * attempt); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); throw deadlock; }
                }
            }
        } catch (AuthenticationException ex) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body("Invalid email or password, or account is disabled");
        }
    }

    @PostMapping("/refresh")
    public AuthResponse refresh(@Valid @RequestBody RefreshRequest request, HttpServletRequest http) {
        return authService.refresh(request.refreshToken(), http.getRemoteAddr(), http.getHeader("User-Agent"));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshRequest request) {
        authService.logout(request.refreshToken());
        return ResponseEntity.noContent().build();
    }

    // ---------- forgot / reset password ----------

    public record ForgotPasswordRequest(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Email String email) {
    }

    public record ResetPasswordRequest(@jakarta.validation.constraints.NotBlank String token,
                                       @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(min = 8, max = 72,
                                               message = "Use at least 8 characters") String newPassword) {
    }

    /** Always answers the same, so it cannot be used to find out which emails have accounts. */
    @PostMapping("/forgot-password")
    public ResponseEntity<java.util.Map<String, String>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request, HttpServletRequest http) {
        passwordResets.requestReset(request.email(), http.getRemoteAddr());
        return ResponseEntity.ok(java.util.Map.of("message", "If an account exists for that email, a reset link is on its way."));
    }

    @GetMapping("/reset-password/check")
    public com.elearning.auth.service.PasswordResetService.TokenInfo checkResetToken(@RequestParam String token) {
        return passwordResets.check(token);
    }

    @PostMapping("/reset-password")
    public ResponseEntity<java.util.Map<String, String>> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        passwordResets.reset(request.token(), request.newPassword());
        return ResponseEntity.ok(java.util.Map.of("message", "Your password has been changed. You can sign in now."));
    }
}
