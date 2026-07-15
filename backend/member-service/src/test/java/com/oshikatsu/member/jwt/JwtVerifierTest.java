package com.oshikatsu.member.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;

class JwtVerifierTest {

  private static final String ISSUER = "oshikatsu-auth";
  private static final String SECRET = "test-secret-test-secret-test-secret-1234";

  private final JwtVerifier verifier = new JwtVerifier(ISSUER, SECRET);

  private SecretKey key(String secret) {
    return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
  }

  private String token(String issuer, String secret, Instant expiresAt) {
    return Jwts.builder()
        .issuer(issuer)
        .subject("user-123")
        .claim("roles", "ROLE_USER")
        .issuedAt(Date.from(Instant.now().minusSeconds(10)))
        .expiration(Date.from(expiresAt))
        .signWith(key(secret), Jwts.SIG.HS256)
        .compact();
  }

  @Test
  void verifyAndGetClaims_returnsClaimsForValidToken() {
    var jwt = token(ISSUER, SECRET, Instant.now().plusSeconds(600));

    var claims = verifier.verifyAndGetClaims(jwt);

    assertThat(claims.getSubject()).isEqualTo("user-123");
    assertThat(claims.get("roles", String.class)).isEqualTo("ROLE_USER");
  }

  @Test
  void verifyAndGetClaims_rejectsWrongIssuer() {
    var jwt = token("evil-issuer", SECRET, Instant.now().plusSeconds(600));

    assertThrows(JwtException.class, () -> verifier.verifyAndGetClaims(jwt));
  }

  @Test
  void verifyAndGetClaims_rejectsWrongSignature() {
    var jwt = token(ISSUER, "another-secret-another-secret-another-secret", Instant.now().plusSeconds(600));

    assertThrows(JwtException.class, () -> verifier.verifyAndGetClaims(jwt));
  }

  @Test
  void verifyAndGetClaims_rejectsExpiredToken() {
    var jwt = token(ISSUER, SECRET, Instant.now().minusSeconds(600));

    assertThrows(JwtException.class, () -> verifier.verifyAndGetClaims(jwt));
  }
}
