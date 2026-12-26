package com.elearning.tenant;

import java.net.URI;

/** Addresses that differ per school: API callbacks get a "/t/{code}" prefix, web-app links use the school's own address. */
public final class TenantUrls {
    public static final String PLATFORM_PERMISSION = "platform.manage";

    private TenantUrls() {
    }

    /** "https://api.example.com/payments/x" becomes "https://api.example.com/t/demo/payments/x" for school "demo". */
    public static String api(String url) {
        if (url == null || TenantContext.isDefault()) return url;
        String prefix = "/t/" + TenantContext.code();
        int i = url.indexOf("/payments/");
        if (i >= 0) return url.substring(0, i) + prefix + url.substring(i);
        return url.replaceAll("/+$", "") + prefix;
    }

    /** The web-app address of the current school when none was configured, derived from the platform's address. */
    public static String defaultPublicUrl(String platformUrl) {
        String base = platformUrl == null ? "http://localhost:4300" : platformUrl.replaceAll("/+$", "");
        Tenant t = TenantContext.current();
        if (t == null || t.isDefault()) return base;
        if (t.publicUrl() != null && !t.publicUrl().isBlank()) return t.publicUrl().replaceAll("/+$", "");
        try {
            URI u = URI.create(base);
            String port = u.getPort() > 0 ? ":" + u.getPort() : "";
            if (!t.domains().isEmpty()) {
                String d = t.domains().get(0);
                return u.getScheme() + "://" + d + (d.endsWith("localhost") ? port : "");
            }
            return u.getScheme() + "://" + t.code() + "." + u.getHost() + port;
        } catch (RuntimeException e) {
            return base;
        }
    }

    /** Swaps the scheme/host/port of a web-app URL (e.g. the payment return page) for the school's own address. */
    public static String frontend(String url, String schoolBase) {
        if (url == null || TenantContext.isDefault() || schoolBase == null) return url;
        try {
            URI u = URI.create(url);
            String rest = (u.getRawPath() == null ? "" : u.getRawPath()) + (u.getRawQuery() == null ? "" : "?" + u.getRawQuery());
            return schoolBase.replaceAll("/+$", "") + rest;
        } catch (RuntimeException e) {
            return url;
        }
    }

    /** Permissions only the system owner holds: platform revenue, coins, schools and sign-in-as. Administrators never get them. */
    public static final java.util.Set<String> OWNER_ONLY = java.util.Set.of(PLATFORM_PERMISSION, "system.owner", "users.impersonate", "coins.manage");

    /** Menus for features that exist on the main site only (the coin economy and the tutor marketplace). */
    public static final java.util.Set<String> PLATFORM_ONLY_MENUS = java.util.Set.of("wallet", "tutors", "tutor", "admin/revenue", "admin/schools");

    public static boolean ownerOnly(String permission) {
        return permission != null && OWNER_ONLY.contains(permission);
    }

    /** Owner-only permissions are hidden inside schools, even from school administrators. */
    public static boolean visible(String permission) {
        return !ownerOnly(permission) || TenantContext.isDefault();
    }

    public static boolean menuVisible(String slugname) {
        return slugname == null || !PLATFORM_ONLY_MENUS.contains(slugname) || TenantContext.isDefault();
    }
}
