package com.elearning.auth.security;

import com.elearning.auth.service.CustomUserDetailService;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwtService;
    private  final CustomUserDetailService userDetailService;

    protected  void doFilterInternal(HttpServletRequest request,
                                     HttpServletResponse response,
                                     FilterChain filterChain) throws ServletException, IOException {
        String authorizationHeader = request.getHeader("Authorization");
        if (authorizationHeader==null||!authorizationHeader.startsWith("Bearer ")){
            filterChain.doFilter(request,response);
            return;
        }
        String token = authorizationHeader.substring(7);
        try {
            String email = jwtService.extractUsername(token);
            if (email!=null&& SecurityContextHolder.getContext().getAuthentication()==null){
                UserDetails userDetails = userDetailService.loadUserByUsername(email);
                String actor = jwtService.impersonator(token);
                if (actor != null && blockedWhileActingAs(request)) {
                    response.setStatus(403);
                    response.setContentType("application/json");
                    response.getWriter().write("{\"status\":403,\"message\":\"Not allowed while signed in as someone else (password and sign-in settings stay private).\"}");
                    return;
                }
                if (actor != null) request.setAttribute("impersonator", actor);
                if (jwtService.isTokenValid(token,userDetails.getUsername())&& userDetails.isEnabled()){
                    UsernamePasswordAuthenticationToken authentication= new UsernamePasswordAuthenticationToken(
                            userDetails,
                            null,
                            userDetails.getAuthorities()
                    );
                    authentication.setDetails(new WebAuthenticationDetailsSource()
                            .buildDetails(request));
                    SecurityContextHolder.getContext()
                            .setAuthentication(authentication);
                }
            }
        }catch (JwtException | IllegalArgumentException | org.springframework.security.core.userdetails.UsernameNotFoundException ex){
            SecurityContextHolder.clearContext();
        }
        filterChain.doFilter(request,response);
    }

    /** Password, sessions and impersonating further are off-limits when acting as someone else. */
    private static boolean blockedWhileActingAs(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String m = request.getMethod();
        if (path.startsWith("/account/password") || path.startsWith("/account/sessions")) return !"GET".equals(m);
        return path.startsWith("/admin/impersonate") || path.contains("/impersonate") || path.startsWith("/me/parent-code");
    }
}
