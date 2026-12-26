package com.elearning.tutor;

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
import com.elearning.coins.CoinLedger;
import com.elearning.coins.CurrencyService;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.entity.ClassLevel;
import com.elearning.notification.entity.NotificationType;
import com.elearning.notification.service.NotificationService;
import com.elearning.storage.StorageService;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * "Name your price" tutoring, like ride-hailing bids: a learner posts what they need and what they will pay per lesson,
 * tutors answer with offers (the same price or their own), the learner picks one. Only then does the tutor pay the platform
 * a commission in coins — a percentage of the agreed price — and both sides see each other's phone number.
 */
@Service
public class TutorJobService {
    static final int OPEN_DAYS = 7;
    static final int MAX_OPEN_PER_LEARNER = 3;

    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final CoinLedger ledger;
    private final CurrencyService currency;
    private final NotificationService notifications;
    private final StorageService storage;

    public TutorJobService(JdbcTemplate jdbc, UserRepository users, CoinLedger ledger, CurrencyService currency, NotificationService notifications, StorageService storage) {
        this.jdbc = jdbc;
        this.users = users;
        this.ledger = ledger;
        this.currency = currency;
        this.notifications = notifications;
        this.storage = storage;
    }

    public record JobRequest(@NotBlank @Size(max = 100) String name,
                             @NotBlank @Pattern(regexp = "^[+0-9 ()-]{7,20}$", message = "Enter a valid phone number") String phone,
                             @NotBlank @Size(max = 120) String subject, String classLevel, @NotBlank @Size(min = 10, max = 2000) String details,
                             @Pattern(regexp = "ONLINE|IN_PERSON|BOTH") String mode, @Size(max = 120) String location,
                             @NotNull @DecimalMin("0.50") @DecimalMax("100000") BigDecimal offeredPrice, @Pattern(regexp = "USD|ZWG") String currency,
                             @Min(1) @Max(14) Integer lessonsPerWeek) {
    }

    public record OfferRequest(@NotNull @DecimalMin("0.50") @DecimalMax("100000") BigDecimal price, @Size(max = 500) String message) {
    }

    public record Offer(Long id, Long tutorId, String tutorName, String avatarUrl, String headline, int acceptedTotal, Integer experienceYears,
                        BigDecimal price, String message, String status, LocalDateTime createdAt, String tutorPhone) {
    }

    /** A learner's own request, with every offer made on it. */
    public record MyJob(Long id, String subject, String classLevel, String classLabel, String details, String mode, String location, BigDecimal offeredPrice,
                        String currency, Integer lessonsPerWeek, String status, LocalDateTime createdAt, LocalDateTime expiresAt, List<Offer> offers) {
    }

    /** What tutors see on the board. The learner's phone stays hidden until they accept the tutor's offer. */
    public record BoardJob(Long id, String learnerFirstName, String subject, String classLevel, String classLabel, String details, String mode, String location,
                           BigDecimal offeredPrice, String currency, Integer lessonsPerWeek, LocalDateTime createdAt, LocalDateTime expiresAt, int offerCount,
                           MyOffer myOffer, long commissionAtOfferedPrice) {
    }

    public record MyOffer(Long id, Long jobId, String subject, String classLabel, BigDecimal price, String currency, String message, String status,
                          LocalDateTime createdAt, String learnerName, String learnerPhone, Long commissionCoins) {
    }

    public record Board(List<BoardJob> jobs, List<MyOffer> myOffers, long coinBalance, int commissionPercent, int commissionMinCoins, int coinsPerUnit, BigDecimal zwgRate) {
    }

    // ------------------------------------------------------------------ learner
    @Transactional
    public MyJob post(String email, JobRequest r) {
        User me = user(email);
        expireOld();
        Integer open = jdbc.queryForObject("SELECT COUNT(*) FROM tutor_jobs WHERE student_id = ? AND status = 'OPEN'", Integer.class, me.getId());
        if (open != null && open >= MAX_OPEN_PER_LEARNER)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You already have " + MAX_OPEN_PER_LEARNER + " open requests. Choose a tutor or cancel one first.");
        ClassLevel cl = ClassLevel.parse(r.classLevel());
        jdbc.update("INSERT INTO tutor_jobs (student_id, name, phone, subject, class_level, details, mode, location, offered_price, currency, lessons_per_week, expires_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW(6) + INTERVAL " + OPEN_DAYS + " DAY)",
                me.getId(), r.name().trim(), r.phone().trim(), r.subject().trim(), cl == null ? null : cl.name(), r.details().trim(),
                r.mode() == null ? "BOTH" : r.mode(), blank(r.location()), r.offeredPrice().setScale(2, RoundingMode.HALF_UP),
                r.currency() == null ? "USD" : r.currency(), r.lessonsPerWeek());
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        notifyMatchingTutors(id, me.getId(), r.subject().trim(), cl);
        return mine(email).stream().filter(j -> j.id().equals(id)).findFirst().orElseThrow();
    }

    @Transactional
    public List<MyJob> mine(String email) {
        User me = user(email);
        expireOld();
        return jdbc.query("SELECT * FROM tutor_jobs WHERE student_id = ? ORDER BY FIELD(status, 'OPEN', 'ASSIGNED', 'CANCELLED', 'EXPIRED'), id DESC LIMIT 50",
                (rs, i) -> {
                    long id = rs.getLong("id");
                    String status = rs.getString("status");
                    Long accepted = (Long) rs.getObject("accepted_offer_id", Long.class);
                    List<Offer> offers = jdbc.query("SELECT o.*, u.full_name, u.avatar_key, u.phone, t.headline, t.accepted_total, t.experience_years FROM tutor_offers o "
                                    + "JOIN users u ON u.id = o.tutor_id JOIN tutor_profiles t ON t.user_id = o.tutor_id WHERE o.job_id = ? AND o.status <> 'WITHDRAWN' "
                                    + "ORDER BY FIELD(o.status, 'ACCEPTED', 'PENDING', 'REJECTED'), o.price, o.id",
                            (o, k) -> new Offer(o.getLong("id"), o.getLong("tutor_id"), o.getString("full_name"),
                                    o.getString("avatar_key") == null ? null : storage.publicUrl(o.getString("avatar_key")), o.getString("headline"),
                                    o.getInt("accepted_total"), (Integer) o.getObject("experience_years", Integer.class), o.getBigDecimal("price"), o.getString("message"),
                                    o.getString("status"), o.getTimestamp("created_at").toLocalDateTime(),
                                    accepted != null && accepted == o.getLong("id") ? o.getString("phone") : null), id);
                    return new MyJob(id, rs.getString("subject"), rs.getString("class_level"), ClassLevel.labelOf(rs.getString("class_level")), rs.getString("details"),
                            rs.getString("mode"), rs.getString("location"), rs.getBigDecimal("offered_price"), rs.getString("currency"),
                            (Integer) rs.getObject("lessons_per_week", Integer.class), status, rs.getTimestamp("created_at").toLocalDateTime(),
                            rs.getTimestamp("expires_at").toLocalDateTime(), offers);
                }, me.getId());
    }

    @Transactional
    public MyJob cancel(String email, Long jobId) {
        User me = user(email);
        Map<String, Object> job = ownJob(me.getId(), jobId);
        if (!"OPEN".equals(job.get("status"))) throw new ResponseStatusException(HttpStatus.CONFLICT, "Only open requests can be cancelled");
        jdbc.update("UPDATE tutor_jobs SET status = 'CANCELLED', decided_at = NOW(6) WHERE id = ?", jobId);
        jdbc.update("UPDATE tutor_offers SET status = 'REJECTED', updated_at = NOW(6) WHERE job_id = ? AND status = 'PENDING'", jobId);
        return mine(email).stream().filter(j -> j.id().equals(jobId)).findFirst().orElseThrow();
    }

    /**
     * The learner picks an offer. The tutor pays the commission in coins now; if their wallet can't cover it the offer is
     * withdrawn and the learner can pick another one.
     */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public MyJob accept(String email, Long jobId, Long offerId) {
        User me = user(email);
        Map<String, Object> job = ownJob(me.getId(), jobId);
        if (!"OPEN".equals(job.get("status"))) throw new ResponseStatusException(HttpStatus.CONFLICT, "This request is no longer open");
        Map<String, Object> offer = jdbc.queryForList("SELECT * FROM tutor_offers WHERE id = ? AND job_id = ?", offerId, jobId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Offer not found"));
        if (!"PENDING".equals(offer.get("status"))) throw new ResponseStatusException(HttpStatus.CONFLICT, "This offer is no longer available");
        long tutorId = ((Number) offer.get("tutor_id")).longValue();
        BigDecimal price = (BigDecimal) offer.get("price");
        long commission = commission(price, (String) job.get("currency"));
        User tutor = users.findById(tutorId).orElseThrow();
        if (ledger.wallet(tutorId).total() < commission) {
            jdbc.update("UPDATE tutor_offers SET status = 'WITHDRAWN', updated_at = NOW(6) WHERE id = ?", offerId);
            notifications.notify(tutor, NotificationType.INVITATION, "You missed a student: top up your coins",
                    me.getFullName() + " chose your offer for " + job.get("subject") + ", but your wallet didn't have the " + commission
                            + " coins commission. Top up and make a new offer if the request is still open.", "/wallet");
            throw new ResponseStatusException(HttpStatus.CONFLICT, tutor.getFullName() + " can't take new students right now. Please choose another offer.");
        }
        String ref = "TJOB-" + jobId + "-" + offerId;
        ledger.debit(tutorId, commission, "TUTOR_COMMISSION", ref, "Commission: " + job.get("subject") + " for " + me.getFullName());
        ledger.platform(commission, "TUTOR_COMMISSION", ref, "Tutoring commission from " + tutor.getFullName());
        jdbc.update("UPDATE tutor_offers SET status = 'ACCEPTED', updated_at = NOW(6) WHERE id = ?", offerId);
        jdbc.update("UPDATE tutor_offers SET status = 'REJECTED', updated_at = NOW(6) WHERE job_id = ? AND id <> ? AND status = 'PENDING'", jobId, offerId);
        jdbc.update("UPDATE tutor_jobs SET status = 'ASSIGNED', accepted_offer_id = ?, commission_coins = ?, decided_at = NOW(6) WHERE id = ?", offerId, commission, jobId);
        jdbc.update("UPDATE tutor_profiles SET accepted_total = accepted_total + 1, updated_at = NOW(6) WHERE user_id = ?", tutorId);
        notifications.notify(tutor, NotificationType.INVITATION, me.getFullName() + " chose you for " + job.get("subject"),
                "Call them on " + job.get("phone") + " to arrange your lessons at " + job.get("currency") + " " + price.toPlainString() + " per lesson. "
                        + commission + " coins commission was taken from your wallet.", "/tutor");
        return mine(email).stream().filter(j -> j.id().equals(jobId)).findFirst().orElseThrow();
    }

    // ------------------------------------------------------------------ tutor
    @Transactional
    public Board board(String email, String subject, String classLevel) {
        User me = user(email);
        requireProfile(me.getId());
        expireOld();
        CoinLedger.Settings s = ledger.settings();
        StringBuilder sql = new StringBuilder("SELECT j.*, (SELECT COUNT(*) FROM tutor_offers o WHERE o.job_id = j.id AND o.status = 'PENDING') offers "
                + "FROM tutor_jobs j WHERE j.status = 'OPEN' AND j.student_id <> ?");
        List<Object> args = new java.util.ArrayList<>(List.of(me.getId()));
        if (subject != null && !subject.isBlank()) { sql.append(" AND LOWER(j.subject) LIKE ?"); args.add("%" + subject.trim().toLowerCase() + "%"); }
        if (classLevel != null && !classLevel.isBlank()) { sql.append(" AND j.class_level = ?"); args.add(ClassLevel.parse(classLevel).name()); }
        sql.append(" ORDER BY j.id DESC LIMIT 100");
        List<MyOffer> offers = myOffers(me.getId());
        List<BoardJob> jobs = jdbc.query(sql.toString(), (rs, i) -> {
            long id = rs.getLong("id");
            String cur = rs.getString("currency");
            BigDecimal offered = rs.getBigDecimal("offered_price");
            return new BoardJob(id, firstName(rs.getString("name")), rs.getString("subject"), rs.getString("class_level"), ClassLevel.labelOf(rs.getString("class_level")),
                    rs.getString("details"), rs.getString("mode"), rs.getString("location"), offered, cur, (Integer) rs.getObject("lessons_per_week", Integer.class),
                    rs.getTimestamp("created_at").toLocalDateTime(), rs.getTimestamp("expires_at").toLocalDateTime(), rs.getInt("offers"),
                    offers.stream().filter(o -> o.jobId() == id && !"WITHDRAWN".equals(o.status())).findFirst().orElse(null), commission(offered, cur));
        }, args.toArray());
        return new Board(jobs, offers, ledger.wallet(me.getId()).total(), s.jobCommissionPercent(), s.jobCommissionMinCoins(), s.coinsPerUnit(), currency.rates().rate());
    }

    /** Make or change an offer. The tutor needs enough coins for the commission at that price, like a driver's balance. */
    @Transactional
    public Board offer(String email, Long jobId, OfferRequest r) {
        User me = user(email);
        requireProfile(me.getId());
        Map<String, Object> job = jdbc.queryForList("SELECT j.*, j.expires_at < NOW(6) expired FROM tutor_jobs j WHERE j.id = ?", jobId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Request not found"));
        if (!"OPEN".equals(job.get("status")) || ((Number) job.get("expired")).intValue() == 1)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This request is no longer open");
        if (((Number) job.get("student_id")).longValue() == me.getId()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot answer your own request");
        BigDecimal price = r.price().setScale(2, RoundingMode.HALF_UP);
        long commission = commission(price, (String) job.get("currency"));
        long balance = ledger.wallet(me.getId()).total();
        if (balance < commission)
            throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED, "You need " + commission + " coins in your wallet to make this offer (you have " + balance
                    + "). The coins are only taken if the learner chooses you.");
        Map<String, Object> existing = jdbc.queryForList("SELECT id, status FROM tutor_offers WHERE job_id = ? AND tutor_id = ?", jobId, me.getId()).stream().findFirst().orElse(null);
        if (existing != null && !"PENDING".equals(existing.get("status")) && !"WITHDRAWN".equals(existing.get("status")))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Your offer on this request was already decided");
        jdbc.update("INSERT INTO tutor_offers (job_id, tutor_id, price, message) VALUES (?, ?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE price = VALUES(price), message = VALUES(message), status = 'PENDING', updated_at = NOW(6)",
                jobId, me.getId(), price, blank(r.message()));
        if (existing == null) users.findById(((Number) job.get("student_id")).longValue()).ifPresent(u -> notifications.notify(u, NotificationType.INVITATION,
                "New offer for " + job.get("subject"), me.getFullName() + " offers " + job.get("currency") + " " + price.toPlainString() + " per lesson.", "/tutors?tab=requests"));
        return board(email, null, null);
    }

    @Transactional
    public Board withdraw(String email, Long offerId) {
        User me = user(email);
        int n = jdbc.update("UPDATE tutor_offers SET status = 'WITHDRAWN', updated_at = NOW(6) WHERE id = ? AND tutor_id = ? AND status = 'PENDING'", offerId, me.getId());
        if (n == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a pending offer can be withdrawn");
        return board(email, null, null);
    }

    // ------------------------------------------------------------------ helpers
    /** Commission in coins: the owner's % of one lesson's price (converted from ZWG at the current rate), never below the minimum. */
    public long commission(BigDecimal price, String cur) {
        CoinLedger.Settings s = ledger.settings();
        BigDecimal usd = price;
        if ("ZWG".equals(cur)) {
            BigDecimal rate = currency.rates().rate();
            usd = rate.signum() > 0 ? price.divide(rate, 4, RoundingMode.HALF_UP) : price;
        }
        long coins = usd.multiply(BigDecimal.valueOf(s.jobCommissionPercent())).multiply(BigDecimal.valueOf(s.coinsPerUnit()))
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.CEILING).longValue();
        return Math.max(coins, s.jobCommissionMinCoins());
    }

    private List<MyOffer> myOffers(Long tutorId) {
        return jdbc.query("SELECT o.*, j.subject, j.class_level, j.currency, j.name, j.phone, j.status job_status, j.commission_coins FROM tutor_offers o "
                        + "JOIN tutor_jobs j ON j.id = o.job_id WHERE o.tutor_id = ? ORDER BY FIELD(o.status, 'ACCEPTED', 'PENDING', 'REJECTED', 'WITHDRAWN'), o.id DESC LIMIT 100",
                (rs, i) -> {
                    boolean won = "ACCEPTED".equals(rs.getString("status"));
                    return new MyOffer(rs.getLong("id"), rs.getLong("job_id"), rs.getString("subject"), ClassLevel.labelOf(rs.getString("class_level")), rs.getBigDecimal("price"),
                            rs.getString("currency"), rs.getString("message"), rs.getString("status"), rs.getTimestamp("created_at").toLocalDateTime(),
                            won ? rs.getString("name") : firstName(rs.getString("name")), won ? rs.getString("phone") : null,
                            won ? (Long) rs.getObject("commission_coins", Long.class) : null);
                }, tutorId);
    }

    private void notifyMatchingTutors(Long jobId, Long learnerId, String subject, ClassLevel cl) {
        List<Long> tutors = jdbc.queryForList("SELECT user_id FROM tutor_profiles WHERE active = 1 AND user_id <> ? AND LOWER(subjects) LIKE ? "
                + (cl == null ? "" : "AND (class_levels IS NULL OR FIND_IN_SET(?, class_levels) > 0) ") + "LIMIT 50", Long.class,
                cl == null ? new Object[]{learnerId, "%" + firstWord(subject) + "%"} : new Object[]{learnerId, "%" + firstWord(subject) + "%", cl.name()});
        for (Long t : tutors) users.findById(t).ifPresent(u -> notifications.notify(u, NotificationType.INVITATION, "New request: " + subject,
                "A learner is looking for a " + subject + " tutor" + (cl == null ? "" : " (" + cl.label() + ")") + ". Make an offer on the requests board.", "/tutor?tab=board"));
    }

    private void expireOld() {
        jdbc.update("UPDATE tutor_offers o JOIN tutor_jobs j ON j.id = o.job_id SET o.status = 'REJECTED', o.updated_at = NOW(6) "
                + "WHERE j.status = 'OPEN' AND j.expires_at < NOW(6) AND o.status = 'PENDING'");
        jdbc.update("UPDATE tutor_jobs SET status = 'EXPIRED', decided_at = NOW(6) WHERE status = 'OPEN' AND expires_at < NOW(6)");
    }

    private Map<String, Object> ownJob(Long userId, Long jobId) {
        return jdbc.queryForList("SELECT * FROM tutor_jobs WHERE id = ? AND student_id = ?", jobId, userId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Request not found"));
    }

    private void requireProfile(Long userId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM tutor_profiles WHERE user_id = ? AND active = 1", Integer.class, userId);
        if (n == null || n == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Create (or switch on) your tutor profile first");
    }

    private User user(String email) {
        return users.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private static String firstName(String name) { return name == null ? "" : name.trim().split("\\s+")[0]; }
    private static String firstWord(String s) { return s.trim().toLowerCase().split("\\s+")[0]; }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
