package com.elearning.integration.core;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.elearning.tenant.TenantContext;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The public address of the API as other systems (an LMS, an LRS, a tool) must call it. Uses
 * app.public-api-url (or the payment callback base) when set; otherwise works it out from the request, including the
 * "/api" prefix IIS adds. School-specific addresses get the "/t/{code}" prefix.
 */
@Component
public class PublicUrls {
    private final String configured;

    public PublicUrls(@Value("${app.public-api-url:${app.payments.callback-base-url:}}") String configured) {
        this.configured = configured == null ? "" : configured.trim().replaceAll("/+$", "");
    }

    public String apiBase(HttpServletRequest request) {
        String base;
        if (!configured.isEmpty()) {
            base = configured;
        } else {
            String proto = header(request, "X-Forwarded-Proto", request.getScheme());
            String host = header(request, "X-Forwarded-Host", header(request, "Host", request.getServerName() + ":" + request.getServerPort()));
            String original = request.getHeader("X-Original-URL");
            boolean viaIis = original != null && original.startsWith("/api");
            base = proto + "://" + host + (viaIis ? "/api" : "");
        }
        return TenantContext.isDefault() ? base : base + "/t/" + TenantContext.code();
    }

    private static String header(HttpServletRequest r, String name, String fallback) {
        String v = r.getHeader(name);
        if (v == null || v.isBlank()) return fallback;
        int comma = v.indexOf(',');
        return (comma > 0 ? v.substring(0, comma) : v).trim();
    }
}
