package com.elearning.payment;

/** How the buyer pays. WEB = redirect to Paynow's page (cards, EcoCash, etc.); mobile methods push a prompt to the phone. */
public enum PaymentMethod {
    WEB(null),
    ECOCASH("ecocash"),
    ONEMONEY("onemoney"),
    INNBUCKS("innbucks"),
    /** Local test provider: pays instantly. Only available when app.payments.test-provider-enabled=true. */
    TEST(null),
    /** Organisations only: bank transfer against an invoice, confirmed by a platform admin. */
    INVOICE(null),
    /** An admin-configured gateway (Stripe, PayPal or custom); the order says which one. */
    GATEWAY(null);

    private final String paynowCode;

    PaymentMethod(String paynowCode) {
        this.paynowCode = paynowCode;
    }

    public String paynowCode() {
        return paynowCode;
    }

    public boolean isMobile() {
        return paynowCode != null;
    }
}
