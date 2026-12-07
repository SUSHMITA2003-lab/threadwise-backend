package com.threadwise.backend.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class JwtTokenService {
    private static final long TOKEN_LIFETIME_SECONDS = 60L * 60L * 24L;
    private static final String ALGORITHM = "HmacSHA256";

    private final byte[] secret;
    private final ObjectMapper objectMapper;

    public JwtTokenService(
            @Value("${threadwise.jwt.secret}") String secret,
            ObjectMapper objectMapper
    ) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.objectMapper = objectMapper;
        if (this.secret.length < 32) {
            throw new IllegalArgumentException(
                    "threadwise.jwt.secret must contain at least 32 characters.");
        }
    }

    public String createToken(String email) {
        try {
            long now = Instant.now().getEpochSecond();
            String header = Base64.getUrlEncoder().withoutPadding().encodeToString(
                    "{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
            String payloadJson = objectMapper.writeValueAsString(new TokenClaims(email, now, now + TOKEN_LIFETIME_SECONDS));
            String payload = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
            String content = header + "." + payload;
            return content + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(sign(content));
        } catch (Exception exception) {
            throw new IllegalStateException("Could not create the login token.", exception);
        }
    }

    public String readEmail(String token) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 3) throw new IllegalArgumentException("Invalid token.");
            String content = parts[0] + "." + parts[1];
            byte[] suppliedSignature = Base64.getUrlDecoder().decode(parts[2]);
            if (!MessageDigest.isEqual(sign(content), suppliedSignature)) {
                throw new IllegalArgumentException("Invalid token signature.");
            }
            JsonNode header = objectMapper.readTree(Base64.getUrlDecoder().decode(parts[0]));
            if (!"HS256".equals(header.path("alg").asText())) {
                throw new IllegalArgumentException("Unsupported token algorithm.");
            }
            JsonNode claims = objectMapper.readTree(Base64.getUrlDecoder().decode(parts[1]));
            if (claims.path("exp").asLong(0) <= Instant.now().getEpochSecond()) {
                throw new IllegalArgumentException("Token has expired.");
            }
            String email = claims.path("sub").asText("");
            if (email.isBlank()) throw new IllegalArgumentException("Token has no account.");
            return email;
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalArgumentException("Invalid login token.", exception);
        }
    }

    private byte[] sign(String value) throws Exception {
        Mac mac = Mac.getInstance(ALGORITHM);
        mac.init(new SecretKeySpec(secret, ALGORITHM));
        return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
    }

    public record TokenClaims(String sub, long iat, long exp) {}
}
