package com.example.floodmonitor.security;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Zustandsloser HS256-JWT-Service ohne externe JWT-Drittbibliothek.
 * Signiert Tokens mit HMAC-SHA256 und prueft Signaturen in konstanter Zeit.
 */
@Service
public class JwtService {

    private static final String HMAC_ALG = "HmacSHA256";
    private static final Base64.Encoder B64_URL_ENC = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64_URL_DEC = Base64.getUrlDecoder();

    private final SecurityProperties properties;
    private final ObjectMapper objectMapper;
    private byte[] signingKey;

    public JwtService(SecurityProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    public void init() {
        String configured = properties.getJwtSecret();
        if (configured != null && configured.trim().length() >= 32) {
            this.signingKey = configured.trim().getBytes(StandardCharsets.UTF_8);
        } else {
            // Ephemerer 256-Bit-Schluessel im Arbeitsspeicher fuer lokale Entwicklung
            byte[] randomKey = new byte[32];
            new SecureRandom().nextBytes(randomKey);
            this.signingKey = randomKey;
        }
    }

    public String generateToken(String username, Role role) {
        long now = Instant.now().getEpochSecond();
        long exp = now + Math.max(60, properties.getJwtExpirationSeconds());

        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "HS256");
        header.put("typ", "JWT");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sub", username);
        payload.put("role", role.name());
        payload.put("iat", now);
        payload.put("exp", exp);

        try {
            String headerB64 = B64_URL_ENC.encodeToString(objectMapper.writeValueAsBytes(header));
            String payloadB64 = B64_URL_ENC.encodeToString(objectMapper.writeValueAsBytes(payload));
            String unsigned = headerB64 + "." + payloadB64;
            String signatureB64 = B64_URL_ENC.encodeToString(sign(unsigned));
            return unsigned + "." + signatureB64;
        } catch (Exception e) {
            throw new IllegalStateException("JWT konnte nicht erstellt werden", e);
        }
    }

    public Optional<JwtPrincipal> verifyToken(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return Optional.empty();
        }
        try {
            String unsigned = parts[0] + "." + parts[1];
            byte[] expectedSig = sign(unsigned);
            byte[] actualSig = B64_URL_DEC.decode(parts[2]);

            if (!MessageDigest.isEqual(expectedSig, actualSig)) {
                return Optional.empty();
            }

            Map<String, Object> header = objectMapper.readValue(
                    B64_URL_DEC.decode(parts[0]), new TypeReference<>() {});
            if (!"HS256".equals(header.get("alg"))) {
                return Optional.empty();
            }

            Map<String, Object> payload = objectMapper.readValue(
                    B64_URL_DEC.decode(parts[1]), new TypeReference<>() {});

            Object expObj = payload.get("exp");
            if (!(expObj instanceof Number)) {
                return Optional.empty();
            }
            long exp = ((Number) expObj).longValue();
            if (Instant.now().getEpochSecond() >= exp) {
                return Optional.empty();
            }

            String sub = String.valueOf(payload.get("sub"));
            String roleStr = String.valueOf(payload.get("role"));
            Role role = Role.valueOf(roleStr);
            return Optional.of(new JwtPrincipal(sub, role, exp));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    public long getExpirationSeconds() {
        return Math.max(60, properties.getJwtExpirationSeconds());
    }

    private byte[] sign(String data) throws Exception {
        Mac mac = Mac.getInstance(HMAC_ALG);
        mac.init(new SecretKeySpec(signingKey, HMAC_ALG));
        return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
    }

    public record JwtPrincipal(String username, Role role, long expiresAtEpochSeconds) {}
}
