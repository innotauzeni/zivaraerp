package com.elearning.coins;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The base currency (USD), a second local currency (ZWG) and the owner's prevailing exchange rate between them. */
@Service
public class CurrencyService {
    private final JdbcTemplate jdbc;

    public CurrencyService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Rates(String base, String alt, BigDecimal rate, LocalDateTime updatedAt, String updatedBy) {
        /** Base amount in the second currency at the current rate. */
        public BigDecimal toAlt(BigDecimal amount) {
            return amount == null ? null : amount.multiply(rate).setScale(2, RoundingMode.HALF_UP);
        }
    }

    public record History(BigDecimal rate, String setBy, LocalDateTime at) {
    }

    public Rates rates() {
        return jdbc.query("SELECT base_currency, alt_currency, rate, updated_at, updated_by FROM currency_settings WHERE id = 1",
                rs -> rs.next() ? new Rates(rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getTimestamp(4).toLocalDateTime(), rs.getString(5))
                        : new Rates("USD", "ZWG", new BigDecimal("26.75"), LocalDateTime.now(), null));
    }

    @Transactional
    public Rates set(BigDecimal rate, String alt, String byName) {
        if (rate == null || rate.signum() <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The rate must be more than 0");
        String a = alt == null || alt.isBlank() ? rates().alt() : alt.trim().toUpperCase();
        if (!a.matches("[A-Z]{3}")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Currency codes have 3 letters, e.g. ZWG");
        jdbc.update("UPDATE currency_settings SET rate = ?, alt_currency = ?, updated_at = NOW(6), updated_by = ? WHERE id = 1", rate, a, byName);
        jdbc.update("INSERT INTO exchange_rate_history (rate, set_by) VALUES (?, ?)", rate, byName);
        return rates();
    }

    public List<History> history() {
        return jdbc.query("SELECT rate, set_by, created_at FROM exchange_rate_history ORDER BY id DESC LIMIT 30",
                (rs, i) -> new History(rs.getBigDecimal(1), rs.getString(2), rs.getTimestamp(3).toLocalDateTime()));
    }
}
