package com.elearning.payment.gateway;

import com.elearning.integration.core.SecretBox;
import com.elearning.payment.PaymentProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Builds the driver context of a gateway: decrypted secrets, parsed config and the public callback URLs. */
@Component
public class GatewayContexts {
    private final SecretBox secretBox;
    private final JsonMapper mapper;
    private final PaymentProperties props;
    private final Map<PaymentGateway.Type, GatewayDriver> drivers = new LinkedHashMap<>();
    private final String brand;
    private final com.elearning.settings.SiteSettingsService siteSettings;
    private final String callbackBase;

    public GatewayContexts(SecretBox secretBox, JsonMapper mapper, PaymentProperties props, List<GatewayDriver> drivers,
                           @Value("${app.brand-name:Zivara}") String brand,
                           @Value("${app.payments.callback-base-url:}") String callbackBase,
                           com.elearning.settings.SiteSettingsService siteSettings) {
        this.siteSettings = siteSettings;
        this.secretBox = secretBox;
        this.mapper = mapper;
        this.props = props;
        drivers.forEach(d -> this.drivers.put(d.type(), d));
        this.brand = brand;
        String base = callbackBase == null || callbackBase.isBlank()
                ? props.resultUrl().replaceAll("/payments/paynow/result/?$", "") : callbackBase;
        this.callbackBase = base.replaceAll("/+$", "");
    }

    public GatewayDriver driver(PaymentGateway g) {
        GatewayDriver d = drivers.get(g.getType());
        if (d == null) throw new GatewayDriver.GatewayException("No driver for " + g.getType());
        return d;
    }

    public GatewayDriver.Ctx ctx(PaymentGateway g) {
        String name = brand;
        try { name = siteSettings.get().siteName(); } catch (RuntimeException ignored) { }
        String returnUrl = props.returnUrl();
        try { returnUrl = com.elearning.tenant.TenantUrls.frontend(returnUrl, siteSettings.get().publicUrl()); } catch (RuntimeException ignored) { }
        return new GatewayDriver.Ctx(g, secrets(g), config(g), returnUrl, webhookUrl(g), props.currency(), name);
    }

    public String webhookUrl(PaymentGateway g) {
        return com.elearning.tenant.TenantUrls.api(callbackBase + "/payments/gateways/" + g.getCode() + "/webhook");
    }

    public Map<String, String> secrets(PaymentGateway g) {
        if (g.getSecretsEnc() == null || g.getSecretsEnc().isBlank()) return new LinkedHashMap<>();
        return mapper.readValue(secretBox.decrypt(g.getSecretsEnc()), new TypeReference<LinkedHashMap<String, String>>() {});
    }

    public void setSecrets(PaymentGateway g, Map<String, String> secrets) {
        g.setSecretsEnc(secrets == null || secrets.isEmpty() ? null : secretBox.encrypt(mapper.writeValueAsString(secrets)));
    }

    public JsonNode config(PaymentGateway g) {
        if (g.getConfig() == null || g.getConfig().isBlank()) return mapper.createObjectNode();
        return mapper.readTree(g.getConfig());
    }
}
