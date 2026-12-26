package com.elearning.coins;

import java.util.List;
import java.util.Map;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.elearning.order.dto.OrderDtos;
import com.elearning.order.service.OrderService;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@Tag(name = "Coins & revenue", description = "Zivara Coins wallet, spending, cash-outs, and the owner's revenue, plans and invoices")
public class CoinController {
    private final CoinService coins;
    private final RevenueService revenue;
    private final CoinLedger ledger;
    private final OrderService orders;
    private final CurrencyService currency;
    private final ManualPaymentService manual;
    private final com.elearning.user.repository.UserRepository users;

    public CoinController(CoinService coins, RevenueService revenue, CoinLedger ledger, OrderService orders, CurrencyService currency,
                          ManualPaymentService manual, com.elearning.user.repository.UserRepository users) {
        this.currency = currency;
        this.manual = manual;
        this.users = users;
        this.coins = coins;
        this.revenue = revenue;
        this.ledger = ledger;
        this.orders = orders;
    }

    // ---------- everyone
    @GetMapping("/coins/wallet")
    public CoinService.WalletView wallet(Authentication auth) { return coins.wallet(auth.getName()); }

    @GetMapping("/coins/packs")
    public Map<String, Object> packs() {
        return Map.of("packs", coins.packs(true), "settings", ledger.settings(), "currency", orders.currency(), "rates", currency.rates(),
                "manualMethods", manual.methods(true));
    }

    @PostMapping("/coins/packs/{id}/buy")
    public OrderDtos.OrderResponse buy(@PathVariable Long id, Authentication auth, @Valid @RequestBody CoinService.BuyPackRequest r) {
        return coins.buyPack(auth.getName(), id, r);
    }

    @PostMapping("/coins/courses/{courseId}/buy")
    public Map<String, Object> buyCourse(@PathVariable Long courseId, Authentication auth) { return coins.buyCourse(auth.getName(), courseId); }

    @PostMapping("/coins/tip")
    public Map<String, Object> tip(Authentication auth, @Valid @RequestBody CoinService.TipRequest r) { return coins.tip(auth.getName(), r); }

    @PostMapping("/coins/courses/{courseId}/feature")
    public Map<String, Object> feature(@PathVariable Long courseId, Authentication auth, @RequestBody Map<String, Integer> body) {
        return coins.feature(auth.getName(), courseId, body.getOrDefault("days", 7));
    }

    @PostMapping("/coins/cashouts")
    public CoinService.Cashout cashout(Authentication auth, @Valid @RequestBody CoinService.CashoutRequest r) { return coins.requestCashout(auth.getName(), r); }

    @GetMapping("/coins/currency")
    public CurrencyService.Rates rates() { return currency.rates(); }

    @PostMapping("/coins/packs/{id}/buy-manual")
    public OrderDtos.OrderResponse buyManual(@PathVariable Long id, Authentication auth, @RequestBody Map<String, Object> body) {
        Object m = body.get("methodId");
        return manual.buyPack(auth.getName(), id, m == null ? null : ((Number) m).longValue(), (String) body.get("payerReference"));
    }

    @PostMapping("/coins/orders/{reference}/payer-reference")
    public Map<String, Object> payerReference(@PathVariable String reference, Authentication auth, @RequestBody Map<String, String> body) {
        manual.addPayerReference(auth.getName(), reference, body.get("payerReference"));
        return Map.of("ok", true);
    }

    // ---------- coin administration
    @PutMapping("/admin/currency")
    @PreAuthorize("hasAuthority('coins.manage')")
    public CurrencyService.Rates setRate(Authentication auth, @RequestBody Map<String, Object> body) {
        String name = users.findByEmail(auth.getName()).map(u -> u.getFullName()).orElse(auth.getName());
        return currency.set(new java.math.BigDecimal(String.valueOf(body.get("rate"))), (String) body.get("altCurrency"), name);
    }

    @GetMapping("/admin/currency/history")
    @PreAuthorize("hasAuthority('coins.manage')")
    public List<CurrencyService.History> rateHistory() { return currency.history(); }

    @GetMapping("/admin/payment-methods")
    @PreAuthorize("hasAuthority('coins.manage')")
    public List<ManualPaymentService.Method> methods() { return manual.methods(false); }

    @PostMapping("/admin/payment-methods")
    @PreAuthorize("hasAuthority('coins.manage')")
    public ManualPaymentService.Method createMethod(@Valid @RequestBody ManualPaymentService.MethodRequest r) { return manual.save(null, r); }

    @PutMapping("/admin/payment-methods/{id}")
    @PreAuthorize("hasAuthority('coins.manage')")
    public ManualPaymentService.Method updateMethod(@PathVariable Long id, @Valid @RequestBody ManualPaymentService.MethodRequest r) { return manual.save(id, r); }

    @GetMapping("/admin/coins/pending-payments")
    @PreAuthorize("hasAuthority('coins.manage')")
    public List<ManualPaymentService.Pending> pendingPayments() { return manual.pending(); }

    @PostMapping("/admin/coins/pending-payments/{reference}/confirm")
    @PreAuthorize("hasAuthority('coins.manage')")
    public OrderDtos.OrderResponse confirmPayment(@PathVariable String reference, @RequestBody(required = false) Map<String, String> body) {
        return orders.confirmInvoice(reference, body == null ? null : body.get("note"));
    }

    @PostMapping("/admin/coins/pending-payments/{reference}/reject")
    @PreAuthorize("hasAuthority('coins.manage')")
    public Map<String, Object> rejectPayment(@PathVariable String reference, @RequestBody(required = false) Map<String, String> body) {
        manual.reject(reference, body == null ? null : body.get("reason"));
        return Map.of("reference", reference, "status", "FAILED");
    }
    @PutMapping("/admin/coins/settings")
    @PreAuthorize("hasAuthority('coins.manage')")
    public CoinLedger.Settings settings(@Valid @RequestBody CoinService.SettingsRequest r) { return coins.saveSettings(r); }

    @GetMapping("/admin/coins/packs")
    @PreAuthorize("hasAuthority('coins.manage')")
    public List<CoinService.Pack> allPacks() { return coins.packs(false); }

    @PostMapping("/admin/coins/packs")
    @PreAuthorize("hasAuthority('coins.manage')")
    public CoinService.Pack createPack(@Valid @RequestBody CoinService.PackRequest r) { return coins.savePack(null, r); }

    @PutMapping("/admin/coins/packs/{id}")
    @PreAuthorize("hasAuthority('coins.manage')")
    public CoinService.Pack updatePack(@PathVariable Long id, @Valid @RequestBody CoinService.PackRequest r) { return coins.savePack(id, r); }

    @GetMapping("/admin/coins/cashouts")
    @PreAuthorize("hasAuthority('coins.manage')")
    public List<CoinService.Cashout> cashouts(@RequestParam(required = false) String status) { return coins.cashouts(null, status); }

    @PostMapping("/admin/coins/cashouts/{id}/paid")
    @PreAuthorize("hasAuthority('coins.manage')")
    public CoinService.Cashout paid(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        return coins.markPaid(id, body == null ? null : body.get("note"));
    }

    @PostMapping("/admin/coins/cashouts/{id}/reject")
    @PreAuthorize("hasAuthority('coins.manage')")
    public CoinService.Cashout reject(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        return coins.reject(id, body == null ? null : body.get("note"));
    }

    @PostMapping("/admin/coins/adjust")
    @PreAuthorize("hasAuthority('coins.manage')")
    public Map<String, Object> adjust(@RequestBody Map<String, Object> body) {
        return coins.adjust(String.valueOf(body.get("email")), ((Number) body.getOrDefault("coins", 0)).longValue(), (String) body.get("note"));
    }

    @GetMapping("/admin/coins/sales")
    @PreAuthorize("hasAuthority('coins.manage')")
    public RevenueService.CoinSales coinSales(@org.springframework.web.bind.annotation.RequestParam(required = false) String status,
                                              @org.springframework.web.bind.annotation.RequestParam(defaultValue = "200") int limit) {
        return revenue.coinSales(status, limit);
    }

    @GetMapping("/admin/revenue")
    @PreAuthorize("hasAuthority('coins.manage')")
    public RevenueService.Summary revenue() { return revenue.summary(orders.currency()); }

    // ---------- school plans & invoices (platform owner)
    @GetMapping("/platform/plans")
    @PreAuthorize("hasAuthority('platform.manage')")
    public List<RevenueService.Plan> plans() { return revenue.plans(); }

    @PostMapping("/platform/plans")
    @PreAuthorize("hasAuthority('platform.manage')")
    public RevenueService.Plan createPlan(@Valid @RequestBody RevenueService.PlanRequest r) { return revenue.savePlan(null, r); }

    @PutMapping("/platform/plans/{id}")
    @PreAuthorize("hasAuthority('platform.manage')")
    public RevenueService.Plan updatePlan(@PathVariable Long id, @Valid @RequestBody RevenueService.PlanRequest r) { return revenue.savePlan(id, r); }

    @GetMapping("/platform/schools/{id}/billing")
    @PreAuthorize("hasAuthority('platform.manage')")
    public Map<String, Object> billing(@PathVariable Long id) { return revenue.schoolBilling(id); }

    @PutMapping("/platform/schools/{id}/plan")
    @PreAuthorize("hasAuthority('platform.manage')")
    public Map<String, Object> assignPlan(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Object plan = body.get("planId");
        revenue.assignPlan(id, plan == null ? null : ((Number) plan).longValue(), (String) body.get("billingEmail"));
        return revenue.schoolBilling(id);
    }

    @PostMapping("/platform/invoices/generate")
    @PreAuthorize("hasAuthority('platform.manage')")
    public List<RevenueService.Invoice> generate(@RequestBody Map<String, String> body) { return revenue.generate(body.get("period")); }

    @GetMapping("/platform/invoices")
    @PreAuthorize("hasAuthority('platform.manage')")
    public List<RevenueService.Invoice> invoices(@RequestParam(required = false) String period, @RequestParam(required = false) String status) {
        return revenue.invoices(period, status);
    }

    @PostMapping("/platform/invoices/{id}/{status}")
    @PreAuthorize("hasAuthority('platform.manage')")
    public Map<String, Object> invoiceStatus(@PathVariable Long id, @PathVariable String status, @RequestBody(required = false) Map<String, String> body) {
        revenue.setInvoiceStatus(id, status.toUpperCase(), body == null ? null : body.get("note"),
                body == null ? null : body.get("currency"), body == null || body.get("amount") == null || body.get("amount").isBlank() ? null : new java.math.BigDecimal(body.get("amount")));
        return Map.of("id", id, "status", status.toUpperCase());
    }
}
