package org.example.common.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * JWT 工具类（HS256，过期时间 24 小时，密钥优先从环境变量 JWT_SECRET 读取）
 */
@Component
public class JwtUtil {

    private static final long EXPIRATION_MS = 24L * 60 * 60 * 1000;
    private static final String DEFAULT_DEV_SECRET = "java-ai-assistant-local-dev-jwt-secret-key-2026";

    private static String resolveSecret() {
        String secret = System.getenv("JWT_SECRET");
        if (secret == null || secret.isBlank()) {
            secret = System.getProperty("JWT_SECRET");
        }
        if (secret == null || secret.isBlank()) {
            secret = DEFAULT_DEV_SECRET;
        }
        if (secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET 长度必须 >= 32 字节（HS256 要求）");
        }
        return secret;
    }

    private static SecretKey getKey() {
        return Keys.hmacShaKeyFor(resolveSecret().getBytes(StandardCharsets.UTF_8));
    }

    public static String createToken(Long userId) {
        Date now = new Date();
        return Jwts.builder()
                .claim("userId", userId)
                .setIssuedAt(now)
                .setExpiration(new Date(now.getTime() + EXPIRATION_MS))
                .signWith(getKey(), SignatureAlgorithm.HS256)
                .compact();
    }

    public static Long getUserId(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Missing Authorization token");
        }
        String raw = token.startsWith("Bearer ") ? token.substring(7).trim() : token.trim();
        Claims claims = Jwts.parserBuilder()
                .setSigningKey(getKey())
                .build()
                .parseClaimsJws(raw)
                .getBody();
        Number uid = claims.get("userId", Number.class);
        if (uid == null) {
            throw new IllegalArgumentException("Invalid token payload");
        }
        return uid.longValue();
    }
}
