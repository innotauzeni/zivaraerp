package com.elearning.coins;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.cart.service.PurchaseRules;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.entity.Course;
import com.elearning.course.repository.CourseRepository;
import com.elearning.course.service.CourseService;
import com.elearning.enrollment.entity.EnrollmentSource;
import com.elearning.enrollment.service.AccessGranter;
import com.elearning.notification.entity.NotificationType;
import com.elearning.notification.service.NotificationService;
import com.elearning.order.dto.OrderDtos;
import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderKind;
import com.elearning.order.service.OrderService;
import com.elearning.payment.PaymentMethod;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Zivara Coins: learners buy coin packs (through the normal payment gateways) and spend coins on courses, live-class
 * tickets and tips; teachers earn coins and cash them out; teachers can spend coins to feature a course. The platform
 * keeps a fee on every coin spend, a fee on every cash-out, and all featured-listing coins.
 */
@Service
public class CoinService {
    private final CoinLedger ledger;
    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final CourseRepository courseRepository;
    private final CourseService courseService;
    private final PurchaseRules purchaseRules;
    private final AccessGranter granter;
    private final OrderService orders;
    private final NotificationService notifications;

    public CoinService(CoinLedger ledger, JdbcTemplate jdbc, UserRepository users, CourseRepository courseRepository, CourseService courseService,
                       PurchaseRules purchaseRules, AccessGranter granter, OrderService orders, NotificationService notifications) {
        this.ledger = ledger;
        this.jdbc = jdbc;
        this.users = users;
        this.courseRepository = courseRepository;
        this.courseService = courseService;
        this.purchaseRules = purchaseRules;
        this.granter = granter;
        this.orders = orders;
        this.notifications = notifications;
    }

    public record Pack(Long id, String name, int coins, int bonusCoins, BigDecimal price, boolean active, int sortOrder) {
    }

    public record Tx(Long id, long amount, String kind, String reference, String note, LocalDateTime createdAt) {
    }

    public record WalletView(long total, long bonus, long bought, long earned, long cashoutable, int coinsPerUnit, String currency,
                             CoinLedger.Settings settings, List<Tx> recent, List<Cashout> cashouts) {
    }

    public record Cashout(Long id, Long userId, String userName, String userEmail, long coins, long feeCoins, BigDecimal amount, String method,
                          String account, String status, String note, LocalDateTime createdAt, LocalDateTime decidedAt) {
    }

    public record BuyPackRequest(@NotNull PaymentMethod method, Long gatewayId, String phone) {
    }

    public record TipRequest(@NotNull Long teacherId, @Min(1) @Max(100000) int coins, @Size(max = 200) String note) {
    }

    public record CashoutRequest(@Min(1) long coins, @NotBlank @Size(max = 40) String method, @NotBlank @Size(max = 120) String account) {
    }

    public record PackRequest(@NotBlank @Size(max = 80) String name, @Min(1) int coins, @Min(0) int bonusCoins, @NotNull BigDecimal price,
                              Boolean active, Integer sortOrder) {
    }

    public record SettingsRequest(Boolean enabled, @Min(1) @Max(100000) int coinsPerUnit, @Min(0) @Max(90) int spendFeePercent,
                                  @Min(0) @Max(90) int cashoutFeePercent, @Min(0) int minCashoutCoins, @Min(0) int featureCoinsPerDay,
                                  @Min(0) @Max(50) Integer jobCommissionPercent, @Min(0) Integer jobCommissionMinCoins) {
    }

    // ------------------------------------------------------------------ wallet
    @Transactional(readOnly = true)
    public WalletView wallet(String email) {
        User me = user(email);
        CoinLedger.Wallet w = ledger.wallet(me.getId());
        CoinLedger.Settings s = ledger.settings();
        List<Tx> recent = jdbc.query("SELECT id, amount, kind, reference, note, created_at FROM coin_transactions WHERE user_id = ? ORDER BY id DESC LIMIT 50",
                (rs, i) -> new Tx(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toLocalDateTime()), me.getId());
        return new WalletView(w.total(), w.bonus(), w.bought(), w.earned(), w.earned(), s.coinsPerUnit(), currency(), s, recent, cashouts(me.getId(), null));
    }

    public List<Pack> packs(boolean activeOnly) {
        return jdbc.query("SELECT id, name, coins, bonus_coins, price, active, sort_order FROM coin_packs " + (activeOnly ? "WHERE active = 1 " : "") + "ORDER BY sort_order, price",
                (rs, i) -> new Pack(rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getBigDecimal(5), rs.getBoolean(6), rs.getInt(7)));
    }

    /** Starts a normal checkout for a coin pack; coins arrive when the payment is confirmed. */
    public OrderDtos.OrderResponse buyPack(String email, Long packId, BuyPackRequest r) {
        requireEnabled();
        Pack p = packs(true).stream().filter(x -> x.id().equals(packId)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "That coin pack is not available"));
        if (r.method() == PaymentMethod.INVOICE) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pay for coins online");
        CourseOrder order = new CourseOrder();
        order.setUser(user(email));
        order.setKind(OrderKind.COINS);
        order.setMethod(r.method());
        order.setSubtotal(p.price());
        order.setDiscountTotal(BigDecimal.ZERO);
        order.setTotal(p.price());
        order.setCoinPackId(p.id());
        order.setCoins(p.coins() + p.bonusCoins());
        orders.attachGateway(order, r.gatewayId(), false);
        return orders.placeOrder(order, r.phone());
    }

    // ------------------------------------------------------------------ spending
    public long coinPrice(Course c) {
        return BigDecimal.valueOf(ledger.settings().coinsPerUnit()).multiply(c.getPrice()).setScale(0, RoundingMode.CEILING).longValue();
    }

    @Transactional
    public Map<String, Object> buyCourse(String email, Long courseId) {
        requireEnabled();
        User me = user(email);
        Course c = courseRepository.findById(courseId).orElseThrow(() -> new ResourceNotFoundException("Course not found"));
        purchaseRules.requirePurchasable(me, c);
        long price = coinPrice(c);
        if (price <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This course is free — just enrol");
        String ref = "COURSE-" + c.getId() + "-" + me.getId();
        ledger.debit(me.getId(), price, "SPEND_COURSE", ref, "Course: " + c.getTitle());
        ledger.paySeller(c.getInstructor().getId(), price, "EARN_SALE", ref, "Sold with coins: " + c.getTitle());
        granter.grant(me, c, EnrollmentSource.PURCHASE, c.getPrice(), null, null);
        notifications.notify(c.getInstructor(), NotificationType.ORDER, "Course sold for coins", me.getFullName() + " bought " + c.getTitle() + " for " + price + " coins.", "/wallet");
        return Map.of("courseId", c.getId(), "coins", price, "balance", ledger.wallet(me.getId()).total());
    }

    @Transactional
    public Map<String, Object> tip(String email, TipRequest r) {
        requireEnabled();
        User me = user(email);
        User teacher = users.findById(r.teacherId()).orElseThrow(() -> new ResourceNotFoundException("Teacher not found"));
        if (teacher.getId().equals(me.getId())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot tip yourself");
        String ref = "TIP-" + me.getId() + "-" + System.currentTimeMillis();
        ledger.debit(me.getId(), r.coins(), "TIP_SENT", ref, "Tip to " + teacher.getFullName());
        long net = ledger.paySeller(teacher.getId(), r.coins(), "TIP_RECEIVED", ref, "Tip from " + me.getFullName());
        notifications.notify(teacher, NotificationType.ORDER, me.getFullName() + " sent you " + r.coins() + " coins",
                (r.note() == null || r.note().isBlank() ? "Thank you for your teaching!" : r.note().trim()) + " (" + net + " coins after fees)", "/wallet");
        return Map.of("coins", r.coins(), "balance", ledger.wallet(me.getId()).total());
    }

    /** Teachers spend coins to show a course first in the catalogue; all of it is platform income. */
    @Transactional
    public Map<String, Object> feature(String email, Long courseId, int days) {
        requireEnabled();
        if (days < 1 || days > 60) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "1 to 60 days");
        Course c = courseService.requireManageable(courseId, email);
        long cost = (long) ledger.settings().featureCoinsPerDay() * days;
        User me = user(email);
        ledger.debit(me.getId(), cost, "FEATURE", "FEATURE-" + courseId, "Featured " + days + " day(s): " + c.getTitle());
        ledger.platform(cost, "FEATURE", "FEATURE-" + courseId, c.getTitle());
        LocalDateTime from = c.getFeaturedUntil() != null && c.getFeaturedUntil().isAfter(LocalDateTime.now()) ? c.getFeaturedUntil() : LocalDateTime.now();
        c.setFeaturedUntil(from.plusDays(days));
        return Map.of("featuredUntil", c.getFeaturedUntil(), "coins", cost);
    }

    // ------------------------------------------------------------------ cash-outs
    @Transactional
    public Cashout requestCashout(String email, CashoutRequest r) {
        requireEnabled();
        User me = user(email);
        CoinLedger.Settings s = ledger.settings();
        if (r.coins() < s.minCashoutCoins()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The minimum cash-out is " + s.minCashoutCoins() + " coins");
        long fee = Math.round(r.coins() * s.cashoutFeePercent() / 100.0);
        BigDecimal amount = BigDecimal.valueOf(r.coins() - fee).divide(BigDecimal.valueOf(s.coinsPerUnit()), 2, RoundingMode.DOWN);
        ledger.debitEarned(me.getId(), r.coins(), "CASHOUT_HOLD", null, "Cash-out requested");
        jdbc.update("INSERT INTO coin_cashouts (user_id, coins, fee_coins, amount, method, account) VALUES (?, ?, ?, ?, ?, ?)",
                me.getId(), r.coins(), fee, amount, r.method().trim(), r.account().trim());
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return cashouts(me.getId(), null).stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow();
    }

    public List<Cashout> cashouts(Long userId, String status) {
        StringBuilder sql = new StringBuilder("SELECT c.id, c.user_id, u.full_name, u.email, c.coins, c.fee_coins, c.amount, c.method, c.account, c.status, c.note, c.created_at, c.decided_at "
                + "FROM coin_cashouts c JOIN users u ON u.id = c.user_id WHERE 1 = 1");
        List<Object> args = new java.util.ArrayList<>();
        if (userId != null) { sql.append(" AND c.user_id = ?"); args.add(userId); }
        if (status != null && !status.isBlank()) { sql.append(" AND c.status = ?"); args.add(status); }
        sql.append(" ORDER BY c.id DESC LIMIT 200");
        return jdbc.query(sql.toString(), (rs, i) -> new Cashout(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getLong(5), rs.getLong(6),
                rs.getBigDecimal(7), rs.getString(8), rs.getString(9), rs.getString(10), rs.getString(11), rs.getTimestamp(12).toLocalDateTime(),
                rs.getTimestamp(13) == null ? null : rs.getTimestamp(13).toLocalDateTime()), args.toArray());
    }

    /** Admin paid the teacher (EcoCash, bank…): the fee becomes platform income. */
    @Transactional
    public Cashout markPaid(Long id, String note) {
        Cashout c = pending(id);
        jdbc.update("UPDATE coin_cashouts SET status = 'PAID', note = ?, decided_at = NOW(6) WHERE id = ?", note, id);
        ledger.platform(c.feeCoins(), "CASHOUT_FEE", "CASHOUT-" + id, "Cash-out fee");
        users.findById(c.userId()).ifPresent(u -> notifications.notify(u, NotificationType.PAYOUT, "Cash-out paid: " + c.amount() + " " + currency(),
                "Sent to " + c.method() + " " + c.account() + ".", "/wallet"));
        return cashouts(null, null).stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
    }

    @Transactional
    public Cashout reject(Long id, String note) {
        Cashout c = pending(id);
        jdbc.update("UPDATE coin_cashouts SET status = 'REJECTED', note = ?, decided_at = NOW(6) WHERE id = ?", note, id);
        ledger.credit(c.userId(), c.coins(), CoinLedger.Pot.EARNED, "CASHOUT_RETURNED", "CASHOUT-" + id, "Cash-out rejected: coins returned");
        return cashouts(null, null).stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
    }

    // ------------------------------------------------------------------ admin
    @Transactional
    public CoinLedger.Settings saveSettings(SettingsRequest r) {
        jdbc.update("UPDATE coin_settings SET enabled = ?, coins_per_unit = ?, spend_fee_percent = ?, cashout_fee_percent = ?, min_cashout_coins = ?, "
                        + "feature_coins_per_day = ?, job_commission_percent = COALESCE(?, job_commission_percent), job_commission_min_coins = COALESCE(?, job_commission_min_coins), "
                        + "updated_at = NOW(6) WHERE id = 1", r.enabled() == null || r.enabled(), r.coinsPerUnit(),
                r.spendFeePercent(), r.cashoutFeePercent(), r.minCashoutCoins(), r.featureCoinsPerDay(), r.jobCommissionPercent(), r.jobCommissionMinCoins());
        return ledger.settings();
    }

    @Transactional
    public Pack savePack(Long id, PackRequest r) {
        if (r.price().signum() <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Price must be more than 0");
        if (id == null) {
            jdbc.update("INSERT INTO coin_packs (name, coins, bonus_coins, price, active, sort_order) VALUES (?, ?, ?, ?, ?, ?)", r.name().trim(), r.coins(),
                    r.bonusCoins(), r.price(), r.active() == null || r.active(), r.sortOrder() == null ? 0 : r.sortOrder());
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        } else {
            jdbc.update("UPDATE coin_packs SET name = ?, coins = ?, bonus_coins = ?, price = ?, active = ?, sort_order = ? WHERE id = ?", r.name().trim(), r.coins(),
                    r.bonusCoins(), r.price(), r.active() == null || r.active(), r.sortOrder() == null ? 0 : r.sortOrder(), id);
        }
        Long fid = id;
        return packs(false).stream().filter(p -> p.id().equals(fid)).findFirst().orElseThrow();
    }

    /** Give (or take back) bonus coins, e.g. a promotion or a correction. */
    @Transactional
    public Map<String, Object> adjust(String email, long coins, String note) {
        User u = users.findByEmail(email.trim().toLowerCase()).orElseThrow(() -> new ResourceNotFoundException("No user with that email"));
        if (coins > 0) ledger.credit(u.getId(), coins, CoinLedger.Pot.BONUS, "ADJUST", null, note == null ? "Bonus from the administrator" : note);
        else if (coins < 0) ledger.debit(u.getId(), -coins, "ADJUST", null, note == null ? "Correction by the administrator" : note);
        return Map.of("email", u.getEmail(), "balance", ledger.wallet(u.getId()).total());
    }

    private Cashout pending(Long id) {
        Cashout c = cashouts(null, null).stream().filter(x -> x.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Cash-out not found"));
        if (!"PENDING".equals(c.status())) throw new ResponseStatusException(HttpStatus.CONFLICT, "This cash-out was already " + c.status().toLowerCase());
        return c;
    }

    private void requireEnabled() {
        if (!ledger.settings().enabled()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, com.elearning.tenant.TenantContext.isDefault() ? "Coins are switched off on this site" : "Coins are only available on the main site");
    }

    private String currency() {
        return orders.currency();
    }

    private User user(String email) {
        return users.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
