package com.elearning.coins;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.order.dto.OrderDtos;
import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderKind;
import com.elearning.order.entity.OrderStatus;
import com.elearning.order.repository.OrderRepository;
import com.elearning.order.service.OrderService;
import com.elearning.payment.PaymentMethod;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Payments the owner confirms by hand: bank transfer (USD or ZWG), cash at the office, a mobile-money merchant code…
 * The buyer gets the instructions and the amount (in ZWG at today's rate when that method takes ZWG), pays, and the
 * owner confirms; then the coins arrive.
 */
@Service
public class ManualPaymentService {
    private final JdbcTemplate jdbc;
    private final CurrencyService currency;
    private final OrderService orders;
    private final OrderRepository orderRepository;
    private final UserRepository users;
    private final CoinService coins;

    public ManualPaymentService(JdbcTemplate jdbc, CurrencyService currency, OrderService orders, OrderRepository orderRepository,
                                UserRepository users, CoinService coins) {
        this.jdbc = jdbc;
        this.currency = currency;
        this.orders = orders;
        this.orderRepository = orderRepository;
        this.users = users;
        this.coins = coins;
    }

    public record Method(Long id, String name, String kind, String currency, String accountDetails, String instructions, boolean active, int sortOrder) {
    }

    public record MethodRequest(@NotBlank @Size(max = 80) String name, @NotBlank String kind, @Size(max = 3) String currency,
                                @Size(max = 500) String accountDetails, @Size(max = 1000) String instructions, Boolean active, Integer sortOrder) {
    }

    public record Pending(String reference, Long userId, String userName, String userEmail, String pack, Integer coins, BigDecimal total,
                          String payCurrency, BigDecimal payAmount, String method, String payerReference, LocalDateTime createdAt) {
    }

    public List<Method> methods(boolean activeOnly) {
        return jdbc.query("SELECT id, name, kind, currency, account_details, instructions, active, sort_order FROM manual_payment_methods "
                + (activeOnly ? "WHERE active = 1 " : "") + "ORDER BY sort_order, id", (rs, i) -> new Method(rs.getLong(1), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getString(5), rs.getString(6), rs.getBoolean(7), rs.getInt(8)));
    }

    @Transactional
    public Method save(Long id, MethodRequest r) {
        String kind = r.kind().trim().toUpperCase(Locale.ROOT);
        if (!List.of("BANK", "CASH", "MOBILE", "OTHER").contains(kind)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Kind must be BANK, CASH, MOBILE or OTHER");
        String cur = r.currency() == null || r.currency().isBlank() ? "USD" : r.currency().trim().toUpperCase(Locale.ROOT);
        if (id == null) {
            jdbc.update("INSERT INTO manual_payment_methods (name, kind, currency, account_details, instructions, active, sort_order) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    r.name().trim(), kind, cur, r.accountDetails(), r.instructions(), r.active() == null || r.active(), r.sortOrder() == null ? 0 : r.sortOrder());
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        } else {
            jdbc.update("UPDATE manual_payment_methods SET name = ?, kind = ?, currency = ?, account_details = ?, instructions = ?, active = ?, sort_order = ? WHERE id = ?",
                    r.name().trim(), kind, cur, r.accountDetails(), r.instructions(), r.active() == null || r.active(), r.sortOrder() == null ? 0 : r.sortOrder(), id);
        }
        Long fid = id;
        return methods(false).stream().filter(m -> m.id().equals(fid)).findFirst().orElseThrow();
    }

    /** Places a coin-pack order to be paid by hand; returns the order with the payment instructions. */
    @Transactional
    public OrderDtos.OrderResponse buyPack(String email, Long packId, Long methodId, String payerReference) {
        Method m = methods(true).stream().filter(x -> x.id().equals(methodId)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "That payment method is not available"));
        CoinService.Pack p = coins.packs(true).stream().filter(x -> x.id().equals(packId)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "That coin pack is not available"));
        User buyer = users.findByEmail(email).orElseThrow();
        CurrencyService.Rates rates = currency.rates();
        boolean alt = m.currency().equalsIgnoreCase(rates.alt());
        BigDecimal amount = alt ? rates.toAlt(p.price()) : p.price();
        String cur = alt ? rates.alt() : rates.base();

        CourseOrder order = new CourseOrder();
        order.setUser(buyer);
        order.setKind(OrderKind.COINS);
        order.setMethod(PaymentMethod.INVOICE);
        order.setSubtotal(p.price());
        order.setDiscountTotal(BigDecimal.ZERO);
        order.setTotal(p.price());
        order.setCoinPackId(p.id());
        order.setCoins(p.coins() + p.bonusCoins());
        order.setManualMethodId(m.id());
        order.setPayCurrency(cur);
        order.setPayAmount(amount);
        OrderDtos.OrderResponse placed = orders.placeOrder(order, null);
        CourseOrder saved = orderRepository.findDetailedByReference(placed.reference()).orElseThrow();
        if (payerReference != null && !payerReference.isBlank()) saved.setProviderReference(payerReference.trim().substring(0, Math.min(100, payerReference.trim().length())));
        saved.setInstructions("Pay " + cur + " " + amount.toPlainString() + (alt ? " (= " + rates.base() + " " + p.price().toPlainString() + " at " + rates.rate().stripTrailingZeros().toPlainString()
                + " " + rates.alt() + " per " + rates.base() + ")" : "") + " by " + m.name() + ". " + (m.accountDetails() == null ? "" : m.accountDetails() + ". ")
                + (m.instructions() == null ? "" : m.instructions() + " ") + "Reference: " + saved.getReference() + ". Your " + (p.coins() + p.bonusCoins())
                + " coins arrive as soon as the payment is confirmed.");
        return OrderDtos.OrderResponse.from(saved);
    }

    public List<Pending> pending() {
        return jdbc.query("SELECT o.reference, u.id, u.full_name, u.email, p.name, o.coins, o.total, o.pay_currency, o.pay_amount, m.name, o.provider_reference, o.created_at "
                        + "FROM orders o JOIN users u ON u.id = o.user_id LEFT JOIN coin_packs p ON p.id = o.coin_pack_id LEFT JOIN manual_payment_methods m ON m.id = o.manual_method_id "
                        + "WHERE o.kind = 'COINS' AND o.method = 'INVOICE' AND o.status = 'PENDING' ORDER BY o.created_at",
                (rs, i) -> new Pending(rs.getString(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), (Integer) rs.getObject(6), rs.getBigDecimal(7),
                        rs.getString(8), rs.getBigDecimal(9), rs.getString(10), rs.getString(11), rs.getTimestamp(12).toLocalDateTime()));
    }

    /** The buyer adds the bank / EcoCash confirmation code after paying. */
    @Transactional
    public void addPayerReference(String email, String reference, String payerReference) {
        CourseOrder o = orderRepository.findDetailedByReference(reference).orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (!o.getUser().getEmail().equalsIgnoreCase(email)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (o.getStatus() != OrderStatus.PENDING) throw new ResponseStatusException(HttpStatus.CONFLICT, "This order is no longer waiting for payment");
        o.setProviderReference(payerReference == null ? null : payerReference.trim().substring(0, Math.min(100, payerReference.trim().length())));
    }

    @Transactional
    public void reject(String reference, String reason) {
        CourseOrder o = orderRepository.findDetailedByReference(reference).orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (o.getStatus() != OrderStatus.PENDING) throw new ResponseStatusException(HttpStatus.CONFLICT, "This order is not pending");
        o.setStatus(OrderStatus.FAILED);
        o.setFailureReason(reason == null || reason.isBlank() ? "Payment not received" : reason.trim());
    }
}
