package com.elearning.coins;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.tenant.Tenant;
import com.elearning.tenant.TenantContext;
import com.elearning.tenant.TenantRegistry;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * The owner's money view: commission on course sales, coin-pack sales, coin fees (on spending and cash-outs), featured
 * listings, and (on the platform) school subscription invoices. Also manages school plans and monthly invoices.
 */
@Service
public class RevenueService {
    private final JdbcTemplate jdbc;
    private final CoinLedger ledger;
    private final TenantRegistry tenants;
    private final CurrencyService currency;

    public RevenueService(JdbcTemplate jdbc, CoinLedger ledger, TenantRegistry tenants, CurrencyService currency) {
        this.currency = currency;
        this.jdbc = jdbc;
        this.ledger = ledger;
        this.tenants = tenants;
    }

    public record Stream(String key, String label, String explanation, BigDecimal total, BigDecimal last30) {
    }

    public record Month(String month, BigDecimal sales, BigDecimal coins, BigDecimal fees, BigDecimal schools) {
    }

    public record Summary(String currency, List<Stream> streams, BigDecimal total, BigDecimal last30, List<Month> months, long coinsInWallets,
                          BigDecimal walletLiability, long pendingCashouts, BigDecimal pendingCashoutAmount, boolean platform) {
    }

    public record Plan(Long id, String name, String description, BigDecimal monthlyBase, BigDecimal pricePerLearner, Integer maxUsers,
                       Integer maxCourses, String features, boolean active, int sortOrder) {
    }

    public record PlanRequest(@NotBlank @Size(max = 80) String name, @Size(max = 500) String description, @NotNull BigDecimal monthlyBase,
                              @NotNull BigDecimal pricePerLearner, Integer maxUsers, Integer maxCourses, @Size(max = 500) String features,
                              Boolean active, Integer sortOrder) {
    }

    public record Invoice(Long id, Long schoolId, String schoolName, String schoolCode, String period, String planName, int learners,
                          BigDecimal amount, String status, String issuedAt, LocalDate dueAt, String paidAt, String note,
                          String altCurrency, BigDecimal altRate, BigDecimal altAmount, String paidCurrency, BigDecimal paidAmount) {
    }

    // ------------------------------------------------------------------ dashboard
    @Transactional(readOnly = true)
    public Summary summary(String currency) {
        int rate = Math.max(1, ledger.settings().coinsPerUnit());
        boolean platform = TenantContext.isDefault();
        String main = "`" + tenants.mainDb() + "`";
        List<Stream> streams = new ArrayList<>();
        streams.add(new Stream("sales", "Commission on course sales", "Your share of every course bought with money",
                money("SELECT COALESCE(SUM(platform_fee), 0) FROM instructor_earnings WHERE type = 'SALE'"),
                money("SELECT COALESCE(SUM(platform_fee), 0) FROM instructor_earnings WHERE type = 'SALE' AND created_at >= NOW() - INTERVAL 30 DAY")));
        streams.add(new Stream("coin-packs", "Coin pack sales", "Money paid for coins (the coins are a liability until spent)",
                money("SELECT COALESCE(SUM(total), 0) FROM orders WHERE kind = 'COINS' AND status = 'PAID'"),
                money("SELECT COALESCE(SUM(total), 0) FROM orders WHERE kind = 'COINS' AND status = 'PAID' AND paid_at >= NOW() - INTERVAL 30 DAY")));
        streams.add(new Stream("coin-fees", "Coin fees", "Your % of coins spent on courses, tickets and tips",
                coins("PLATFORM_FEE", false, rate), coins("PLATFORM_FEE", true, rate)));
        streams.add(new Stream("cashout-fees", "Cash-out fees", "Your % when teachers turn earned coins into money",
                coins("CASHOUT_FEE", false, rate), coins("CASHOUT_FEE", true, rate)));
        streams.add(new Stream("tutoring", "Tutor packages", "Coins tutors spend to accept students for extra lessons",
                coins("TUTOR_PACKAGE", false, rate), coins("TUTOR_PACKAGE", true, rate)));
        streams.add(new Stream("tutor-commission", "Tutoring commission", "Coins tutors pay when a student accepts their offer on a name-your-price request",
                coins("TUTOR_COMMISSION", false, rate), coins("TUTOR_COMMISSION", true, rate)));
        streams.add(new Stream("organisations", "Organisation purchases", "Seats and catalogue subscriptions bought by companies and schools (your share is in the course commission)",
                money("SELECT COALESCE(SUM(total), 0) FROM orders WHERE kind IN ('SEATS', 'SUBSCRIPTION') AND status = 'PAID'"),
                money("SELECT COALESCE(SUM(total), 0) FROM orders WHERE kind IN ('SEATS', 'SUBSCRIPTION') AND status = 'PAID' AND paid_at >= NOW() - INTERVAL 30 DAY")));
        streams.add(new Stream("featured", "Featured courses", "Coins teachers spend to appear first in the catalogue",
                coins("FEATURE", false, rate), coins("FEATURE", true, rate)));
        if (platform) {
            streams.add(new Stream("schools", "School subscriptions", "Paid monthly invoices from schools on your platform",
                    money("SELECT COALESCE(SUM(amount), 0) FROM " + main + ".school_invoices WHERE status = 'PAID'"),
                    money("SELECT COALESCE(SUM(amount), 0) FROM " + main + ".school_invoices WHERE status = 'PAID' AND paid_at >= NOW() - INTERVAL 30 DAY")));
        }
        // coin-pack money becomes "earned" when coins are spent; to avoid double counting, the total uses fees, not pack sales
        BigDecimal total = BigDecimal.ZERO, last30 = BigDecimal.ZERO;
        for (Stream s : streams) if (!s.key().equals("coin-packs") && !s.key().equals("organisations")) { total = total.add(s.total()); last30 = last30.add(s.last30()); }

        List<Month> months = new ArrayList<>();
        YearMonth now = YearMonth.now();
        for (int i = 5; i >= 0; i--) {
            YearMonth m = now.minusMonths(i);
            String from = m.atDay(1) + " 00:00:00", to = m.plusMonths(1).atDay(1) + " 00:00:00";
            BigDecimal sales = money("SELECT COALESCE(SUM(platform_fee), 0) FROM instructor_earnings WHERE type = 'SALE' AND created_at >= ? AND created_at < ?", from, to);
            BigDecimal packs = money("SELECT COALESCE(SUM(total), 0) FROM orders WHERE kind = 'COINS' AND status = 'PAID' AND paid_at >= ? AND paid_at < ?", from, to);
            Long feeCoins = jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM coin_transactions WHERE user_id IS NULL AND created_at >= ? AND created_at < ?", Long.class, from, to);
            BigDecimal schools = platform ? money("SELECT COALESCE(SUM(amount), 0) FROM " + main + ".school_invoices WHERE status = 'PAID' AND paid_at >= ? AND paid_at < ?", from, to) : BigDecimal.ZERO;
            months.add(new Month(m.toString(), sales, packs, toMoney(feeCoins == null ? 0 : feeCoins, rate), schools));
        }
        Long inWallets = jdbc.queryForObject("SELECT COALESCE(SUM(balance + earned_balance), 0) FROM coin_wallets", Long.class);
        Map<String, Object> pend = jdbc.queryForMap("SELECT COUNT(*) n, COALESCE(SUM(amount), 0) amt FROM coin_cashouts WHERE status = 'PENDING'");
        return new Summary(currency, streams, total, last30, months, inWallets == null ? 0 : inWallets, toMoney(inWallets == null ? 0 : inWallets, rate),
                ((Number) pend.get("n")).longValue(), (BigDecimal) pend.get("amt"), platform);
    }

    public record CoinSale(String reference, String buyer, String email, String pack, Integer coins, BigDecimal total, String currency, String method,
                           String payCurrency, BigDecimal payAmount, String status, LocalDateTime createdAt, LocalDateTime paidAt) {
    }

    public record CoinSales(List<CoinSale> sales, long paidCount, BigDecimal paidTotal, long coinsSold, BigDecimal last30, long pendingCount) {
    }

    /** Every coin pack bought on the site, newest first, with totals. */
    public CoinSales coinSales(String status, int limit) {
        StringBuilder sql = new StringBuilder("SELECT o.reference, u.full_name, u.email, p.name, o.coins, o.total, o.currency, o.method, o.pay_currency, o.pay_amount, "
                + "o.status, o.created_at, o.paid_at FROM orders o JOIN users u ON u.id = o.user_id LEFT JOIN coin_packs p ON p.id = o.coin_pack_id WHERE o.kind = 'COINS'");
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank()) { sql.append(" AND o.status = ?"); args.add(status.trim().toUpperCase()); }
        sql.append(" ORDER BY o.id DESC LIMIT ").append(Math.min(Math.max(limit, 1), 1000));
        List<CoinSale> rows = jdbc.query(sql.toString(), (rs, i) -> new CoinSale(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                (Integer) rs.getObject(5, Integer.class), rs.getBigDecimal(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getBigDecimal(10), rs.getString(11),
                rs.getTimestamp(12).toLocalDateTime(), rs.getTimestamp(13) == null ? null : rs.getTimestamp(13).toLocalDateTime()), args.toArray());
        Map<String, Object> t = jdbc.queryForMap("SELECT COUNT(*) n, COALESCE(SUM(total), 0) amt, COALESCE(SUM(coins), 0) c, "
                + "COALESCE(SUM(CASE WHEN paid_at >= NOW() - INTERVAL 30 DAY THEN total ELSE 0 END), 0) l30 FROM orders WHERE kind = 'COINS' AND status = 'PAID'");
        Long pending = jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE kind = 'COINS' AND status = 'PENDING'", Long.class);
        return new CoinSales(rows, ((Number) t.get("n")).longValue(), (BigDecimal) t.get("amt"), ((Number) t.get("c")).longValue(), (BigDecimal) t.get("l30"),
                pending == null ? 0 : pending);
    }

    // ------------------------------------------------------------------ school plans and invoices (platform only)
    public List<Plan> plans() {
        requirePlatform();
        return jdbc.query("SELECT id, name, description, monthly_base, price_per_learner, max_users, max_courses, features, active, sort_order FROM `"
                + tenants.mainDb() + "`.platform_plans ORDER BY sort_order, id", (rs, i) -> new Plan(rs.getLong(1), rs.getString(2), rs.getString(3),
                rs.getBigDecimal(4), rs.getBigDecimal(5), (Integer) rs.getObject(6), (Integer) rs.getObject(7), rs.getString(8), rs.getBoolean(9), rs.getInt(10)));
    }

    @Transactional
    public Plan savePlan(Long id, PlanRequest r) {
        requirePlatform();
        String t = "`" + tenants.mainDb() + "`.platform_plans";
        if (id == null) {
            jdbc.update("INSERT INTO " + t + " (name, description, monthly_base, price_per_learner, max_users, max_courses, features, active, sort_order) VALUES (?,?,?,?,?,?,?,?,?)",
                    r.name().trim(), r.description(), r.monthlyBase(), r.pricePerLearner(), r.maxUsers(), r.maxCourses(), r.features(), r.active() == null || r.active(),
                    r.sortOrder() == null ? 0 : r.sortOrder());
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        } else {
            jdbc.update("UPDATE " + t + " SET name=?, description=?, monthly_base=?, price_per_learner=?, max_users=?, max_courses=?, features=?, active=?, sort_order=? WHERE id=?",
                    r.name().trim(), r.description(), r.monthlyBase(), r.pricePerLearner(), r.maxUsers(), r.maxCourses(), r.features(), r.active() == null || r.active(),
                    r.sortOrder() == null ? 0 : r.sortOrder(), id);
        }
        Long fid = id;
        return plans().stream().filter(p -> p.id().equals(fid)).findFirst().orElseThrow();
    }

    /** Puts a school on a plan; its user and course limits follow the plan. */
    @Transactional
    public void assignPlan(Long schoolId, Long planId, String billingEmail) {
        requirePlatform();
        String main = "`" + tenants.mainDb() + "`";
        Plan p = planId == null ? null : plans().stream().filter(x -> x.id().equals(planId)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Plan not found"));
        int n = jdbc.update("UPDATE " + main + ".tenants SET plan_id = ?, billing_email = ?, max_users = ?, max_courses = ?, updated_at = NOW(6) WHERE id = ?",
                planId, billingEmail == null || billingEmail.isBlank() ? null : billingEmail.trim(), p == null ? null : p.maxUsers(), p == null ? null : p.maxCourses(), schoolId);
        if (n == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "School not found");
        tenants.refresh();
    }

    /** One invoice per school on a plan for the month: base fee + learners × price. Already-issued months are skipped. */
    @Transactional
    public List<Invoice> generate(String period) {
        requirePlatform();
        YearMonth ym;
        try { ym = YearMonth.parse(period); } catch (RuntimeException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Period must look like 2026-01"); }
        String main = "`" + tenants.mainDb() + "`";
        for (Tenant t : tenants.schools()) {
            if (!t.active()) continue;
            Map<String, Object> row = jdbc.queryForList("SELECT p.name, p.monthly_base, p.price_per_learner FROM " + main + ".tenants s JOIN " + main
                    + ".platform_plans p ON p.id = s.plan_id WHERE s.id = ?", t.id()).stream().findFirst().orElse(null);
            if (row == null) continue;
            Integer learners = jdbc.queryForObject("SELECT COUNT(DISTINCT u.id) FROM `" + t.dbName() + "`.users u JOIN `" + t.dbName() + "`.user_roles ur ON ur.user_id = u.id JOIN `"
                    + t.dbName() + "`.roles r ON r.id = ur.role_id WHERE r.name = 'STUDENT' AND u.status = 'ACTIVE'", Integer.class);
            int n = learners == null ? 0 : learners;
            BigDecimal amount = ((BigDecimal) row.get("monthly_base")).add(((BigDecimal) row.get("price_per_learner")).multiply(BigDecimal.valueOf(n))).setScale(2, RoundingMode.HALF_UP);
            CurrencyService.Rates rates = currency.rates();
            jdbc.update("INSERT IGNORE INTO " + main + ".school_invoices (tenant_id, period, plan_name, learners, amount, due_at, alt_currency, alt_rate, alt_amount) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    t.id(), ym.toString(), row.get("name"), n, amount, ym.plusMonths(1).atDay(7), rates.alt(), rates.rate(), rates.toAlt(amount));
        }
        return invoices(ym.toString(), null);
    }

    public List<Invoice> invoices(String period, String status) {
        requirePlatform();
        String main = "`" + tenants.mainDb() + "`";
        StringBuilder sql = new StringBuilder("SELECT i.id, i.tenant_id, s.name, s.code, i.period, i.plan_name, i.learners, i.amount, i.status, i.issued_at, i.due_at, i.paid_at, i.note, i.alt_currency, i.alt_rate, i.alt_amount, i.paid_currency, i.paid_amount FROM "
                + main + ".school_invoices i JOIN " + main + ".tenants s ON s.id = i.tenant_id WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (period != null && !period.isBlank()) { sql.append(" AND i.period = ?"); args.add(period); }
        if (status != null && !status.isBlank()) { sql.append(" AND i.status = ?"); args.add(status); }
        sql.append(" ORDER BY i.period DESC, s.name");
        return jdbc.query(sql.toString(), (rs, i) -> new Invoice(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                rs.getInt(7), rs.getBigDecimal(8), rs.getString(9), String.valueOf(rs.getTimestamp(10)), rs.getDate(11).toLocalDate(),
                rs.getTimestamp(12) == null ? null : String.valueOf(rs.getTimestamp(12)), rs.getString(13), rs.getString(14), rs.getBigDecimal(15), rs.getBigDecimal(16),
                rs.getString(17), rs.getBigDecimal(18)), args.toArray());
    }

    @Transactional
    public void setInvoiceStatus(Long id, String status, String note, String paidCurrency, BigDecimal paidAmount) {
        requirePlatform();
        if (!List.of("PAID", "VOID", "ISSUED").contains(status)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown status");
        int n = jdbc.update("UPDATE `" + tenants.mainDb() + "`.school_invoices SET status = ?, paid_at = " + ("PAID".equals(status) ? "NOW(6)" : "NULL")
                + ", note = ?, paid_currency = ?, paid_amount = ? WHERE id = ?", status, note, "PAID".equals(status) ? paidCurrency : null, "PAID".equals(status) ? paidAmount : null, id);
        if (n == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Invoice not found");
    }

    public Map<String, Object> schoolBilling(Long schoolId) {
        requirePlatform();
        return jdbc.queryForList("SELECT plan_id planId, billing_email billingEmail FROM `" + tenants.mainDb() + "`.tenants WHERE id = ?", schoolId).stream().findFirst()
                .map(m -> (Map<String, Object>) new LinkedHashMap<>(m)).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "School not found"));
    }

    // ------------------------------------------------------------------ helpers
    private void requirePlatform() {
        if (!TenantContext.isDefault()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    private BigDecimal money(String sql, Object... args) {
        BigDecimal v = jdbc.queryForObject(sql, BigDecimal.class, args);
        return v == null ? BigDecimal.ZERO : v.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal coins(String kind, boolean last30, int rate) {
        Long v = jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM coin_transactions WHERE user_id IS NULL AND kind = ?"
                + (last30 ? " AND created_at >= NOW() - INTERVAL 30 DAY" : ""), Long.class, kind);
        return toMoney(v == null ? 0 : v, rate);
    }

    private static BigDecimal toMoney(long coins, int rate) {
        return BigDecimal.valueOf(coins).divide(BigDecimal.valueOf(rate), 2, RoundingMode.HALF_UP);
    }
}
