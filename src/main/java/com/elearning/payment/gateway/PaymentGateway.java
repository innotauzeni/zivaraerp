package com.elearning.payment.gateway;

import com.elearning.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A payment gateway configured by the platform admin (Stripe, PayPal or a custom HTTP integration). */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "payment_gateways")
public class PaymentGateway extends BaseEntity {
    /** IVERI = EcoCash via iVeri; OPPWA = COPYandPAY hosted widget (ZimSwitch, Visa, Mastercard). */
    public enum Type { STRIPE, PAYPAL, CUSTOM, IVERI, OPPWA }

    /** Who sees it at checkout. */
    public enum Audience { ALL, PERSONAL, ORGANIZATION }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 60, unique = true)
    private String code;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Type type;

    @Column(length = 300)
    private String description;

    @Column(length = 40)
    private String icon;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "test_mode", nullable = false)
    private boolean testMode = true;

    @Column(name = "requires_phone", nullable = false)
    private boolean requiresPhone;

    @Enumerated(EnumType.STRING)
    @Column(name = "available_for", nullable = false, length = 20)
    private Audience availableFor = Audience.ALL;

    @Column(length = 200)
    private String currencies;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(columnDefinition = "MEDIUMTEXT")
    private String config;

    @Column(name = "secrets_enc", columnDefinition = "TEXT")
    private String secretsEnc;

    public boolean supportsCurrency(String currency) {
        if (currencies == null || currencies.isBlank()) return true;
        for (String c : currencies.split(",")) if (c.trim().equalsIgnoreCase(currency)) return true;
        return false;
    }
}
