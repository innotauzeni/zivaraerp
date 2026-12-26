package com.elearning.owner;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

/** Checks that the signed-in person is a system owner (has the system.owner permission). */
public final class OwnerGuard {
    private OwnerGuard() {
    }

    public static boolean isOwner() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getAuthorities().stream().anyMatch(g -> "system.owner".equals(g.getAuthority()));
    }

    public static void requireOwner(String message) {
        if (!isOwner()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, message);
    }
}
