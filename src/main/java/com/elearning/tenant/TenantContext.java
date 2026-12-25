package com.elearning.tenant;

import java.util.function.Supplier;

/** The school the current request or job works for. Unset means the platform (default) tenant. */
public final class TenantContext {
    private static final ThreadLocal<Tenant> CURRENT = new ThreadLocal<>();
    private static volatile Tenant defaultTenant;

    private TenantContext() {
    }

    static void setDefault(Tenant t) {
        defaultTenant = t;
    }

    public static Tenant current() {
        Tenant t = CURRENT.get();
        return t != null ? t : defaultTenant;
    }

    public static String code() {
        Tenant t = current();
        return t == null ? "main" : t.code();
    }

    public static boolean isDefault() {
        Tenant t = current();
        return t == null || t.isDefault();
    }

    public static void run(Tenant tenant, Runnable action) {
        Tenant previous = CURRENT.get();
        CURRENT.set(tenant);
        try {
            action.run();
        } finally {
            if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
        }
    }

    public static <T> T call(Tenant tenant, Supplier<T> action) {
        Tenant previous = CURRENT.get();
        CURRENT.set(tenant);
        try {
            return action.get();
        } finally {
            if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
        }
    }

    /** Carries the caller's tenant into background threads (used as the executor's task decorator). */
    public static Runnable wrap(Runnable action) {
        Tenant captured = CURRENT.get();
        if (captured == null) return action;
        return () -> run(captured, action);
    }
}
