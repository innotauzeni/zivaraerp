package com.elearning.rbac.entity;

/** Permission names seeded in the V3 migration. Use these in @PreAuthorize("hasAuthority('...')"). */
public final class PermissionNames {
    public static final String LEARNING_VIEW = "learning.view";
    public static final String CATEGORIES_MANAGE = "categories.manage";
    public static final String COURSES_VIEW_OWN = "courses.view_own";
    public static final String COURSES_CREATE = "courses.create";
    public static final String COURSES_EDIT = "courses.edit";
    public static final String COURSES_PUBLISH = "courses.publish";
    public static final String COURSES_DELETE = "courses.delete";
    /** Lets the holder edit/publish/delete any course, not just their own. */
    public static final String COURSES_MANAGE_ALL = "courses.manage_all";
    /** View students enrolled in own courses (added in V5). */
    public static final String COURSES_STUDENTS = "courses.students";
    /** All orders (added in V6). */
    public static final String ORDERS_VIEW = "orders.view";
    public static final String ORDERS_REFUND = "orders.refund";
    /** Coupons, earnings, payouts, admin reports (added in V7). */
    public static final String COUPONS_MANAGE_OWN = "coupons.manage_own";
    public static final String COUPONS_MANAGE_ALL = "coupons.manage_all";
    public static final String EARNINGS_VIEW_OWN = "earnings.view_own";
    public static final String PAYOUTS_MANAGE = "payouts.manage";
    public static final String REPORTS_VIEW = "reports.view";
    /** Organisations (added in V8). */
    public static final String ORGANIZATIONS_MANAGE = "organizations.manage";
    public static final String ORDERS_CONFIRM = "orders.confirm";
    public static final String USERS_VIEW = "users.view";
    public static final String USERS_MANAGE = "users.manage";
    public static final String ROLES_MANAGE = "roles.manage";
    public static final String MENUS_MANAGE = "menus.manage";

    private PermissionNames() {
    }
}
