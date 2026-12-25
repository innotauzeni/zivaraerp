package com.elearning.tenant;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Picks the school for each request, before security runs. In order:
 * a "/t/{code}/..." path prefix (used in payment and webhook callback addresses), the X-Tenant header (a code),
 * the X-Tenant-Host header (sent by the web app with the address in the browser), X-Forwarded-Host, then Host.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class TenantFilter extends OncePerRequestFilter {
    private static final Pattern PREFIX = Pattern.compile("^/t/([a-z0-9-]{2,30})(/.*)$");
    private final TenantRegistry registry;

    public TenantFilter(TenantRegistry registry) {
        this.registry = registry;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        Matcher m = PREFIX.matcher(path);
        Tenant tenant;
        if (m.matches()) {
            tenant = registry.byCode(m.group(1));
        } else if (notBlank(request.getHeader("X-Tenant"))) {
            tenant = registry.byCode(request.getHeader("X-Tenant"));
        } else if (notBlank(request.getHeader("X-Tenant-Host"))) {
            tenant = registry.resolveHost(request.getHeader("X-Tenant-Host"));
        } else if (notBlank(request.getHeader("X-Forwarded-Host"))) {
            tenant = registry.resolveHost(request.getHeader("X-Forwarded-Host"));
        } else {
            tenant = registry.resolveHost(request.getHeader("Host"));
        }

        if (tenant == null) {
            reject(response, 404, "There is no school at this address.");
            return;
        }
        if (!tenant.active() && !path.startsWith("/files/")) {
            reject(response, 403, tenant.status() == Tenant.Status.SUSPENDED
                    ? "This school's account is suspended. Please contact the platform administrator."
                    : "This school is still being set up. Please try again shortly.");
            return;
        }
        response.setHeader("X-Tenant", tenant.code());
        Tenant t = tenant;
        try {
            TenantContext.run(t, () -> {
                try {
                    if (m.matches()) request.getRequestDispatcher(m.group(2)).forward(request, response);
                    else chain.doFilter(request, response);
                } catch (IOException | ServletException e) {
                    throw new Wrapped(e);
                }
            });
        } catch (Wrapped w) {
            if (w.getCause() instanceof IOException io) throw io;
            throw (ServletException) w.getCause();
        }
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static void reject(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"status\":" + status + ",\"message\":\"" + message + "\"}");
    }

    private static final class Wrapped extends RuntimeException {
        Wrapped(Exception cause) {
            super(cause);
        }
    }
}
