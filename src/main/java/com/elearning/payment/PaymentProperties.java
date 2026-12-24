package com.elearning.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.payments")
public record PaymentProperties(
        String currency,
        /** Front-end page Paynow sends the buyer back to; "?reference=..." is appended. */
        String returnUrl,
        /** Public API URL Paynow POSTs payment results to (must be reachable from the internet). */
        String resultUrl,
        boolean testProviderEnabled,
        Paynow paynow
) {
    public record Paynow(
            String integrationId,
            String integrationKey,
            /** In Paynow test mode only the merchant's own email is accepted; set it here to override the buyer's. */
            String authEmail
    ) {
    }
}
