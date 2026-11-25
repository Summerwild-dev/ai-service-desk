package com.aidesk.aiservicedesk.common;

import com.aidesk.aiservicedesk.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.security.Keys;
import java.util.Base64;
import java.util.Date;
import java.util.Objects;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

@Component
public class JwtUtil {
    private final SecretKey key;
    private final long expiration;
    private final JwtParser parser;

    public JwtUtil(JwtProperties properties) {
        if (properties.getSecret() == null || properties.getSecret().isBlank()) {
            throw new IllegalArgumentException("请配置 jwt.secret");
        }
        key = Keys.hmacShaKeyFor(Base64.getDecoder().decode(properties.getSecret()));
        expiration = properties.getExpiration();
        if (expiration <= 0) {
            throw new IllegalArgumentException("jwt.expiration 必须为正数（毫秒）");
        }
        parser = Jwts.parser().verifyWith(key).build();
    }

    /**
     * 生成token
     * @param userId
     * @return
     */
    public String generateToken(Long userId, String role) {
        Date issuedAt = new Date();
        return Jwts.builder()
                .subject(Objects.requireNonNull(userId, "用户 ID 不能为空").toString())
                .claim("role", Objects.requireNonNull(role, "用户角色不能为空"))
                .issuedAt(issuedAt)
                .expiration(new Date(Math.addExact(issuedAt.getTime(), expiration)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    public Claims parseToken(String token) {
        var signed = parser.parseSignedClaims(token);
        if (!Jwts.SIG.HS256.getId().equals(signed.getHeader().getAlgorithm())) {
            throw new UnsupportedJwtException("Token 必须使用 HS256 签名");
        }
        Claims claims = signed.getPayload();
        // JJWT 会校验已有的过期时间；本项目同时要求令牌必须包含该字段。
        if (claims.getExpiration() == null) {
            throw new MalformedJwtException("Token 缺少过期时间");
        }
        return claims;
    }
}
