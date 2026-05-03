package com.oshikatsu.member.jwt;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class JwtVerifier {
  private final String expectedIssuer;
  private final SecretKey key;

  public JwtVerifier(
      @Value("${app.jwt.issuer}") String expectedIssuer,
      @Value("${app.jwt.secret}") String secret
  ) {
    this.expectedIssuer = expectedIssuer;
    this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
  }

  public Claims verifyAndGetClaims(String jwt) {
    var parser = Jwts.parser()
        .verifyWith(key)
        .requireIssuer(expectedIssuer)
        .build();
    return parser.parseSignedClaims(jwt).getPayload();
  }
}

