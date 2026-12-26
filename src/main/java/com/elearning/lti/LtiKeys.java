package com.elearning.lti;

import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.Key;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.elearning.integration.core.SecretBox;
import com.elearning.tenant.TenantContext;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwsHeader;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.LocatorAdapter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Our RSA signing key (one per school, created on first use, published as a JWKS) and verification of others' JWTs. */
@Component
public class LtiKeys {
    public record Signing(String kid, PrivateKey key) {
    }

    private final JdbcTemplate jdbc;
    private final SecretBox secrets;
    private final JsonMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build();
    private final Map<String, Signing> signing = new ConcurrentHashMap<>();
    private final Map<String, CachedJwks> remote = new ConcurrentHashMap<>();

    private record CachedJwks(JsonNode keys, long fetchedAt) {
    }

    public LtiKeys(JdbcTemplate jdbc, SecretBox secrets, JsonMapper json) {
        this.jdbc = jdbc;
        this.secrets = secrets;
        this.json = json;
    }

    public synchronized Signing signing() {
        return signing.computeIfAbsent(TenantContext.code(), k -> {
            Map<String, Object> row = jdbc.queryForList("SELECT kid, private_enc FROM lti_keys ORDER BY created_at DESC LIMIT 1").stream().findFirst().orElse(null);
            if (row == null) { create(); row = jdbc.queryForList("SELECT kid, private_enc FROM lti_keys ORDER BY created_at DESC LIMIT 1").get(0); }
            try {
                byte[] der = Base64.getDecoder().decode(secrets.decrypt((String) row.get("private_enc")));
                return new Signing((String) row.get("kid"), KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der)));
            } catch (Exception e) {
                throw new IllegalStateException("Could not load the LTI signing key", e);
            }
        });
    }

    /** {"keys":[...]} for /lti/jwks. */
    public String jwks() {
        signing();
        StringBuilder sb = new StringBuilder("{\"keys\":[");
        boolean first = true;
        for (String jwk : jdbc.queryForList("SELECT public_jwk FROM lti_keys ORDER BY created_at DESC", String.class)) {
            if (!first) sb.append(',');
            sb.append(jwk);
            first = false;
        }
        return sb.append("]}").toString();
    }

    private void create() {
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(2048);
            KeyPair kp = g.generateKeyPair();
            RSAPublicKey pub = (RSAPublicKey) kp.getPublic();
            String kid = UUID.randomUUID().toString().substring(0, 18);
            Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
            String jwk = "{\"kty\":\"RSA\",\"alg\":\"RS256\",\"use\":\"sig\",\"kid\":\"" + kid + "\",\"n\":\"" + b64.encodeToString(unsigned(pub.getModulus()))
                    + "\",\"e\":\"" + b64.encodeToString(unsigned(pub.getPublicExponent())) + "\"}";
            jdbc.update("INSERT INTO lti_keys (kid, private_enc, public_jwk) VALUES (?, ?, ?)", kid,
                    secrets.encrypt(Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded())), jwk);
        } catch (Exception e) {
            throw new IllegalStateException("Could not create the LTI signing key", e);
        }
    }

    private static byte[] unsigned(BigInteger v) {
        byte[] b = v.toByteArray();
        if (b.length > 1 && b[0] == 0) { byte[] t = new byte[b.length - 1]; System.arraycopy(b, 1, t, 0, t.length); return t; }
        return b;
    }

    /** Verifies a JWT signed by a key published at jwksUrl (cached 10 minutes, refetched once for an unknown kid). */
    public Claims verify(String token, String jwksUrl) {
        return Jwts.parser().clockSkewSeconds(60).keyLocator(new LocatorAdapter<Key>() {
            @Override
            protected Key locate(JwsHeader header) {
                return publicKey(jwksUrl, header.getKeyId());
            }
        }).build().parseSignedClaims(token).getPayload();
    }

    private PublicKey publicKey(String url, String kid) {
        PublicKey k = find(keys(url, false), kid);
        if (k == null) k = find(keys(url, true), kid);
        if (k == null) throw new IllegalArgumentException("No key " + kid + " at " + url);
        return k;
    }

    private JsonNode keys(String url, boolean refresh) {
        CachedJwks c = remote.get(url);
        if (!refresh && c != null && System.currentTimeMillis() - c.fetchedAt() < 600_000) return c.keys();
        try {
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15)).GET().build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() / 100 != 2) throw new IllegalStateException("JWKS " + url + " answered " + r.statusCode());
            JsonNode keys = json.readTree(r.body()).path("keys");
            remote.put(url, new CachedJwks(keys, System.currentTimeMillis()));
            return keys;
        } catch (Exception e) {
            throw new IllegalStateException("Could not read the key set at " + url + ": " + e.getMessage(), e);
        }
    }

    private static PublicKey find(JsonNode keys, String kid) {
        for (JsonNode k : keys) {
            if (!"RSA".equals(k.path("kty").asString())) continue;
            if (kid != null && !kid.equals(k.path("kid").asString(null)) && keys.size() > 1) continue;
            try {
                BigInteger n = new BigInteger(1, Base64.getUrlDecoder().decode(k.path("n").asString()));
                BigInteger e = new BigInteger(1, Base64.getUrlDecoder().decode(k.path("e").asString()));
                return KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(n, e));
            } catch (Exception ignored) {
            }
        }
        return null;
    }
}
