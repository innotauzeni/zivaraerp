package com.elearning.auth.security;

import com.elearning.auth.service.CustomUserDetailService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final CustomUserDetailService customUserDetailService;

    @Bean
    public PasswordEncoder passwordEncoder(){
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception{
        return configuration.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http)throws Exception{
        http
                .csrf(csrf -> csrf.disable())
                // SCORM packages are shown in a frame inside the course player (same site only)
                // SCORM runs in a frame on our own site (same origin); LTI pages are framed by the LMS, so no frame rule there
                .headers(h -> h.frameOptions(fo -> fo.disable()).addHeaderWriter(new org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter(
                        request -> !request.getRequestURI().contains("/lti/"),
                        new org.springframework.security.web.header.writers.frameoptions.XFrameOptionsHeaderWriter(
                                org.springframework.security.web.header.writers.frameoptions.XFrameOptionsHeaderWriter.XFrameOptionsMode.SAMEORIGIN))))
                .cors(Customizer.withDefaults())
                // missing/expired token -> 401 so clients know to refresh (default would be 403)
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .userDetailsService(customUserDetailService)
                .authorizeHttpRequests(auth -> auth

                .requestMatchers(
                        "/auth/**",
                        "/error",
                        "/v3/api-docs/**",
                        "/swagger-ui/**",
                        "/swagger-ui.html",
//                        actuator endpoints
                        "/actuator/health",
                        "/actuator/health/**",
                        "/actuator/prometheus"
                        ).permitAll()
                        .requestMatchers(
                                "/actuator/info",
                                "/actuator/metrics",
                                "/actuator/metrics/**"
                        ).hasRole("ADMIN")

                        // Paynow server-to-server callback, verified by its SHA-512 hash
                        .requestMatchers(HttpMethod.POST, "/payments/paynow/result", "/payments/gateways/*/webhook").permitAll()
                        .requestMatchers(HttpMethod.GET, "/payments/gateways/*/pay", "/site/branding").permitAll()
                        // SCORM files: access is checked by the signed, short-lived token in the path
                        .requestMatchers(HttpMethod.GET, "/scorm/*/*/**").permitAll()
                        // live-class WebSocket: access is checked by the signed ticket in the URL
                        .requestMatchers(HttpMethod.GET, "/live/ws").permitAll()
                        // tutor directory and requests are open to parents and learners without an account
                        .requestMatchers(HttpMethod.GET, "/tutors", "/tutors/*", "/coins/currency").permitAll()
                        .requestMatchers(HttpMethod.POST, "/tutors/*/requests").permitAll()
                        // xAPI content authenticates with its own launch credentials; LTI uses signed JWTs
                        .requestMatchers("/xapi/**", "/lti/**").permitAll()
                        // order matters: these must be matched before the public /courses/*
                        .requestMatchers(HttpMethod.GET, "/courses/mine", "/courses/admin").authenticated()
                        .requestMatchers(HttpMethod.GET,
                                "/categories", "/categories/*",
                                "/courses", "/courses/*", "/courses/*/curriculum",
                                "/files/**", "/catalog/**", "/instructors/*",
                                "/courses/*/reviews", "/courses/*/reviews/summary", "/reels",
                                "/certificates/*/verify", "/certificates/*/pdf", "/resources/*/link").permitAll()
                        .requestMatchers(HttpMethod.POST, "/reels/*/view").permitAll()

                        .anyRequest().authenticated())


                .addFilterBefore(
                        jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class
                );
        return http.build();
    }

    /** Browser origins allowed to call the API (comma-separated APP_CORS_ORIGINS). */
    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins:http://localhost:4200}") List<String> origins) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(origins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Tenant", "X-Tenant-Host"));
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
