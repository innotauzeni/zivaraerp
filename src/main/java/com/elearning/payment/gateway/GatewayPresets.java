package com.elearning.payment.gateway;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

/**
 * Starting points for the "Add gateway" dialog. Stripe/PayPal use built-in drivers; the others are recipes for the
 * custom HTTP driver. Always confirm URLs and field names against the provider's documentation for your account.
 */
@Component
@RequiredArgsConstructor
public class GatewayPresets {
    private final JsonMapper mapper;

    public record Preset(String id, String name, PaymentGateway.Type type, String description, String icon, boolean requiresPhone,
                         String currencies, List<String> secretNames, JsonNode config, String notes, String docsUrl, boolean verified) {
    }

    public List<Preset> all() {
        return List.of(
                new Preset("iveri-ecocash", "EcoCash (iVeri)", PaymentGateway.Type.IVERI, "Approve on your phone with your EcoCash PIN", "smartphone", true,
                        "USD,ZWG", List.of("certificateId", "applicationId"),
                        json("""
                        { "merchantCity": "Harare", "panPrefix": "910012", "phoneFormat": "LOCAL", "timeoutSeconds": 180,
                          "endpoint": "https://portal.host.iveri.com/api/transactions" }"""),
                        "Uses the iVeri Enterprise WebAPI (Command Debit) like your IveriPaymentForm project: the phone number is sent as PAN "
                                + "910012 + 07XXXXXXXX. Paste your iVeri CertificateID and ApplicationID. Test mode sends Mode \"Test\", otherwise \"LIVE\". "
                                + "The buyer gets an EcoCash prompt; the order completes as soon as iVeri answers.",
                        null, true),
                new Preset("oppwa-zimswitch", "ZimSwitch card (OPPWA)", PaymentGateway.Type.OPPWA, "Pay with a ZimSwitch, Visa or Mastercard card", "credit-card", false,
                        "USD,ZWG", List.of("accessToken", "entityId", "webhookKey"),
                        json("""
                        { "brands": "PRIVATE_LABEL", "paymentType": "DB" }"""),
                        "OPPWA COPYandPAY hosted card form (as in your ZimSwitchController). Paste the Bearer access token and entity ID from OPPWA. "
                                + "ZimSwitch is the PRIVATE_LABEL brand on your entity; add VISA MASTER to Brands to also accept international cards. "
                                + "Test mode uses eu-test.oppwa.com. Optional: set the webhook URL shown here in OPPWA and paste its decryption key as webhookKey.",
                        "https://docs.oppwa.com/integrations/widget", true),
                new Preset("stripe", "Card (Stripe)", PaymentGateway.Type.STRIPE, "Visa, Mastercard, Apple Pay, Google Pay", "credit-card", false, "",
                        List.of("secretKey", "webhookSecret"), json("{}"),
                        "Use your sk_test_… key in test mode. In the Stripe dashboard add a webhook to the URL shown on this page with the events "
                                + "checkout.session.completed, checkout.session.async_payment_succeeded, checkout.session.async_payment_failed and "
                                + "checkout.session.expired, then paste its signing secret (whsec_…).",
                        "https://docs.stripe.com/payments/checkout", true),
                new Preset("paypal", "PayPal", PaymentGateway.Type.PAYPAL, "Pay with your PayPal account or card", "wallet", false, "USD,EUR,GBP,AUD,CAD",
                        List.of("clientId", "clientSecret"), json("{}"),
                        "Create an app at developer.paypal.com. Test mode uses the sandbox. Optionally add a webhook to the URL shown here "
                                + "(CHECKOUT.ORDER.APPROVED, PAYMENT.CAPTURE.COMPLETED); payments are also confirmed when the buyer returns.",
                        "https://developer.paypal.com/docs/checkout/", true),
                new Preset("paystack", "Paystack", PaymentGateway.Type.CUSTOM, "Cards, bank and mobile money (Africa)", "credit-card", false,
                        "NGN,GHS,ZAR,KES,USD", List.of("secretKey"), json("""
                        {
                          "initiate": { "method": "POST", "url": "https://api.paystack.co/transaction/initialize",
                            "headers": { "Authorization": "Bearer {{secret.secretKey}}" }, "bodyType": "JSON",
                            "body": "{\\n  \\"email\\": \\"{{buyer.email}}\\",\\n  \\"amount\\": {{order.amountMinor}},\\n  \\"currency\\": \\"{{order.currency}}\\",\\n  \\"reference\\": \\"{{order.reference}}\\",\\n  \\"callback_url\\": \\"{{urls.return}}\\"\\n}" },
                          "response": { "successPath": "status", "successValues": "true", "redirectUrlPath": "data.authorization_url",
                            "providerReferencePath": "data.reference", "errorPath": "message" },
                          "poll": { "method": "GET", "url": "https://api.paystack.co/transaction/verify/{{order.reference}}",
                            "headers": { "Authorization": "Bearer {{secret.secretKey}}" }, "bodyType": "NONE", "body": "" },
                          "status": { "statusPath": "data.status", "amountPath": "data.amount", "amountDivisor": 100,
                            "paidValues": "success", "failedValues": "failed,reversed", "cancelledValues": "" },
                          "webhook": { "referencePath": "data.reference", "referenceKind": "ORDER", "signatureMode": "HMAC_SHA512",
                            "signatureHeader": "x-paystack-signature", "signatureSecret": "secretKey", "signatureEncoding": "HEX" }
                        }"""),
                        "Use your sk_test_… secret key. Set the webhook URL shown on this page in Paystack → Settings → API Keys & Webhooks.",
                        "https://paystack.com/docs/api/transaction/", true),
                new Preset("flutterwave", "Flutterwave", PaymentGateway.Type.CUSTOM, "Cards, mobile money and bank transfer", "credit-card", false,
                        "", List.of("secretKey", "webhookHash"), json("""
                        {
                          "initiate": { "method": "POST", "url": "https://api.flutterwave.com/v3/payments",
                            "headers": { "Authorization": "Bearer {{secret.secretKey}}" }, "bodyType": "JSON",
                            "body": "{\\n  \\"tx_ref\\": \\"{{order.reference}}\\",\\n  \\"amount\\": \\"{{order.amount}}\\",\\n  \\"currency\\": \\"{{order.currency}}\\",\\n  \\"redirect_url\\": \\"{{urls.return}}\\",\\n  \\"customer\\": { \\"email\\": \\"{{buyer.email}}\\", \\"name\\": \\"{{buyer.name}}\\" },\\n  \\"customizations\\": { \\"title\\": \\"{{brand}}\\", \\"description\\": \\"{{order.description}}\\" }\\n}" },
                          "response": { "successPath": "status", "successValues": "success", "redirectUrlPath": "data.link", "errorPath": "message" },
                          "poll": { "method": "GET", "url": "https://api.flutterwave.com/v3/transactions/verify_by_reference?tx_ref={{order.reference}}",
                            "headers": { "Authorization": "Bearer {{secret.secretKey}}" }, "bodyType": "NONE", "body": "" },
                          "status": { "statusPath": "data.status", "amountPath": "data.amount", "amountDivisor": 1, "providerReferencePath": "data.id",
                            "paidValues": "successful", "failedValues": "failed", "cancelledValues": "cancelled" },
                          "webhook": { "referencePath": "data.tx_ref", "referenceKind": "ORDER", "signatureMode": "HEADER_EQUALS",
                            "signatureHeader": "verif-hash", "signatureSecret": "webhookHash" }
                        }"""),
                        "Set the webhook URL shown on this page in Flutterwave → Settings → Webhooks, and choose a secret hash (paste the same value as webhookHash).",
                        "https://developer.flutterwave.com/docs/flutterwave-standard-1", true),
                new Preset("ecocash", "EcoCash (direct)", PaymentGateway.Type.CUSTOM, "Approve the payment on your phone", "smartphone", true,
                        "USD,ZWG", List.of("apiKey"), json("""
                        {
                          "initiate": { "method": "POST", "url": "https://developers.ecocash.co.zw/api/ecocash_pay/api/v2/payment/instant/c2b/sandbox",
                            "headers": { "X-API-KEY": "{{secret.apiKey}}" }, "bodyType": "JSON",
                            "body": "{\\n  \\"customerMsisdn\\": \\"{{buyer.phoneIntl}}\\",\\n  \\"amount\\": {{order.amount}},\\n  \\"reason\\": \\"{{order.description}}\\",\\n  \\"currency\\": \\"{{order.currency}}\\",\\n  \\"sourceReference\\": \\"{{order.reference}}\\"\\n}" },
                          "response": { "errorPath": "message" },
                          "instructions": "Check your phone and enter your EcoCash PIN to approve {{order.currency}} {{order.amount}}.",
                          "poll": { "method": "POST", "url": "https://developers.ecocash.co.zw/api/ecocash_pay/api/v1/transaction/c2b/status/sandbox",
                            "headers": { "X-API-KEY": "{{secret.apiKey}}" }, "bodyType": "JSON",
                            "body": "{\\n  \\"sourceMobileNumber\\": \\"{{buyer.phoneIntl}}\\",\\n  \\"sourceReference\\": \\"{{order.reference}}\\"\\n}" },
                          "status": { "statusPath": "status", "amountPath": "amount.amount", "amountDivisor": 1,
                            "paidValues": "SUCCESS,COMPLETED", "failedValues": "FAILED,DECLINED", "cancelledValues": "CANCELLED" },
                          "webhook": { "referencePath": "sourceReference", "referenceKind": "ORDER", "signatureMode": "NONE" }
                        }"""),
                        "STARTER TEMPLATE — confirm every URL, field name and status value in the EcoCash developer portal for your merchant account, "
                                + "and replace /sandbox with /live for production. EcoCash, OneMoney and InnBucks are also available through Paynow.",
                        "https://developers.ecocash.co.zw", false),
                new Preset("bank-hosted", "Bank / ZimSwitch card page", PaymentGateway.Type.CUSTOM, "Pay by local bank card (ZimSwitch, Visa, Mastercard)",
                        "landmark", false, "USD,ZWG", List.of("merchantId", "apiKey", "webhookSecret"), json("""
                        {
                          "initiate": { "method": "POST", "url": "https://payments.your-bank.co.zw/api/checkout",
                            "headers": { "Authorization": "Bearer {{secret.apiKey}}" }, "bodyType": "JSON",
                            "body": "{\\n  \\"merchantId\\": \\"{{secret.merchantId}}\\",\\n  \\"amount\\": \\"{{order.amount}}\\",\\n  \\"currency\\": \\"{{order.currency}}\\",\\n  \\"reference\\": \\"{{order.reference}}\\",\\n  \\"description\\": \\"{{order.description}}\\",\\n  \\"returnUrl\\": \\"{{urls.return}}\\",\\n  \\"notifyUrl\\": \\"{{urls.webhook}}\\"\\n}" },
                          "response": { "redirectUrlPath": "checkoutUrl", "providerReferencePath": "transactionId", "errorPath": "message" },
                          "poll": { "method": "GET", "url": "https://payments.your-bank.co.zw/api/transactions/{{order.reference}}",
                            "headers": { "Authorization": "Bearer {{secret.apiKey}}" }, "bodyType": "NONE", "body": "" },
                          "status": { "statusPath": "status", "amountPath": "amount", "amountDivisor": 1,
                            "paidValues": "PAID,SUCCESS,APPROVED", "failedValues": "FAILED,DECLINED", "cancelledValues": "CANCELLED" },
                          "webhook": { "referencePath": "reference", "referenceKind": "ORDER", "signatureMode": "HMAC_SHA256",
                            "signatureHeader": "X-Signature", "signatureSecret": "webhookSecret", "signatureEncoding": "HEX" }
                        }"""),
                        "TEMPLATE — ZimSwitch online card payments are offered through acquiring banks and aggregators, each with its own API. "
                                + "Replace the URLs and field names with the ones in your bank's integration guide.",
                        null, false),
                new Preset("blank", "Custom gateway", PaymentGateway.Type.CUSTOM, "Any payment provider with an HTTP API", "plug", false, "",
                        List.of("apiKey"), json("""
                        {
                          "initiate": { "method": "POST", "url": "https://", "headers": { "Authorization": "Bearer {{secret.apiKey}}" }, "bodyType": "JSON",
                            "body": "{\\n  \\"reference\\": \\"{{order.reference}}\\",\\n  \\"amount\\": \\"{{order.amount}}\\",\\n  \\"currency\\": \\"{{order.currency}}\\",\\n  \\"returnUrl\\": \\"{{urls.return}}\\"\\n}" },
                          "response": { "redirectUrlPath": "", "providerReferencePath": "", "errorPath": "message" },
                          "status": { "statusPath": "", "amountPath": "", "amountDivisor": 1, "paidValues": "paid,success", "failedValues": "failed", "cancelledValues": "cancelled" },
                          "webhook": { "referencePath": "reference", "referenceKind": "ORDER", "signatureMode": "NONE" }
                        }"""),
                        "Fill in each step from the provider's API documentation, then use “Test start payment”.", null, false));
    }

    private JsonNode json(String s) {
        return mapper.readTree(s);
    }
}
