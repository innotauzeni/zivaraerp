package com.elearning.coins;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.order.entity.CourseOrder;

/**
 * The coin bookkeeping. Each wallet has three pots: bonus coins (free, spend only), bought coins (spend only) and
 * earned coins (from sales, tips and tickets; the only ones that can be cashed out). Spending uses bonus first,
 * then bought, then earned. Every movement is a row in coin_transactions; the platform's income rows have no user.
 */
@Component
public class CoinLedger {
    private static final Logger log = LoggerFactory.getLogger(CoinLedger.class);
    public enum Pot { BONUS, BOUGHT, EARNED }

    private final JdbcTemplate jdbc;

    public CoinLedger(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Settings(boolean enabled, int coinsPerUnit, int spendFeePercent, int cashoutFeePercent, int minCashoutCoins, int featureCoinsPerDay,
                           int jobCommissionPercent, int jobCommissionMinCoins) {
    }

    public record Wallet(long bonus, long bought, long earned) {
        public long total() { return bonus + bought + earned; }
    }

    public Settings settings() {
        if (!com.elearning.tenant.TenantContext.isDefault()) return new Settings(false, 100, 0, 0, 0, 0, 0, 0);
        return jdbc.query("SELECT enabled, coins_per_unit, spend_fee_percent, cashout_fee_percent, min_cashout_coins, feature_coins_per_day, job_commission_percent, job_commission_min_coins FROM coin_settings WHERE id = 1",
                rs -> rs.next() ? new Settings(rs.getBoolean(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5), rs.getInt(6), rs.getInt(7), rs.getInt(8))
                        : new Settings(true, 100, 20, 10, 1000, 200, 10, 10));
    }

    public Wallet wallet(Long userId) {
        return jdbc.query("SELECT bonus_balance, balance, earned_balance FROM coin_wallets WHERE user_id = ?",
                rs -> rs.next() ? new Wallet(rs.getLong(1), rs.getLong(2), rs.getLong(3)) : new Wallet(0, 0, 0), userId);
    }

    /** Adds coins to one pot and records why. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void credit(Long userId, long amount, Pot pot, String kind, String reference, String note) {
        if (amount <= 0) return;
        ensureWallet(userId);
        String col = switch (pot) { case BONUS -> "bonus_balance"; case BOUGHT -> "balance"; case EARNED -> "earned_balance"; };
        jdbc.update("UPDATE coin_wallets SET " + col + " = " + col + " + ?, updated_at = NOW(6) WHERE user_id = ?", amount, userId);
        record(userId, amount, kind, reference, note);
    }

    /** Takes coins (bonus, then bought, then earned). Refuses when the wallet does not hold enough. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void debit(Long userId, long amount, String kind, String reference, String note) {
        if (amount <= 0) return;
        ensureWallet(userId);
        Wallet w = jdbc.query("SELECT bonus_balance, balance, earned_balance FROM coin_wallets WHERE user_id = ? FOR UPDATE",
                rs -> { rs.next(); return new Wallet(rs.getLong(1), rs.getLong(2), rs.getLong(3)); }, userId);
        if (w.total() < amount) {
            throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED, "Not enough coins: you need " + amount + " and have " + w.total() + ". Top up your wallet.");
        }
        long left = amount;
        long fromBonus = Math.min(left, w.bonus()); left -= fromBonus;
        long fromBought = Math.min(left, w.bought()); left -= fromBought;
        long fromEarned = left;
        jdbc.update("UPDATE coin_wallets SET bonus_balance = bonus_balance - ?, balance = balance - ?, earned_balance = earned_balance - ?, updated_at = NOW(6) WHERE user_id = ?",
                fromBonus, fromBought, fromEarned, userId);
        record(userId, -amount, kind, reference, note);
    }

    /** Takes coins from the earned pot only (cash-outs). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void debitEarned(Long userId, long amount, String kind, String reference, String note) {
        ensureWallet(userId);
        int n = jdbc.update("UPDATE coin_wallets SET earned_balance = earned_balance - ?, updated_at = NOW(6) WHERE user_id = ? AND earned_balance >= ?", amount, userId, amount);
        if (n == 0) throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED, "You can only cash out coins you have earned");
        record(userId, -amount, kind, reference, note);
    }

    /** Income for the platform (fees, featured listings…), recorded without a user. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void platform(long amount, String kind, String reference, String note) {
        if (amount > 0) record(null, amount, kind, reference, note);
    }

    /** Splits a payment between a seller (earned coins) and the platform fee. Returns what the seller got. */
    @Transactional(propagation = Propagation.MANDATORY)
    public long paySeller(Long sellerId, long gross, String kind, String reference, String note) {
        int pct = settings().spendFeePercent();
        long fee = Math.round(gross * pct / 100.0);
        long net = gross - fee;
        credit(sellerId, net, Pot.EARNED, kind, reference, note);
        platform(fee, "PLATFORM_FEE", reference, note + " (" + pct + "% fee)");
        return net;
    }

    /** Called when a coin-pack order is paid: bought coins plus any bonus. Idempotent per order. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void creditPurchase(CourseOrder order) {
        Integer done = jdbc.queryForObject("SELECT COUNT(*) FROM coin_transactions WHERE kind = 'PURCHASE' AND reference = ?", Integer.class, order.getReference());
        if (done != null && done > 0) return;
        Map<String, Object> pack = order.getCoinPackId() == null ? null
                : jdbc.queryForList("SELECT coins, bonus_coins, name FROM coin_packs WHERE id = ?", order.getCoinPackId()).stream().findFirst().orElse(null);
        long coins = pack == null ? (order.getCoins() == null ? 0 : order.getCoins()) : ((Number) pack.get("coins")).longValue();
        long bonus = pack == null ? 0 : ((Number) pack.get("bonus_coins")).longValue();
        credit(order.getUser().getId(), coins, Pot.BOUGHT, "PURCHASE", order.getReference(), "Bought " + (pack == null ? "coins" : pack.get("name") + " pack"));
        credit(order.getUser().getId(), bonus, Pot.BONUS, "BONUS", order.getReference(), "Bonus coins");
        log.info("Order {}: {} + {} coins credited", order.getReference(), coins, bonus);
    }

    private void ensureWallet(Long userId) {
        jdbc.update("INSERT IGNORE INTO coin_wallets (user_id) VALUES (?)", userId);
    }

    private void record(Long userId, long amount, String kind, String reference, String note) {
        jdbc.update("INSERT INTO coin_transactions (user_id, amount, kind, reference, note) VALUES (?, ?, ?, ?, ?)", userId, amount, kind,
                reference == null ? null : reference.substring(0, Math.min(80, reference.length())),
                note == null ? null : note.substring(0, Math.min(255, note.length())));
    }
}
