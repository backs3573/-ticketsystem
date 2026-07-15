package com.oshikatsu.auth.jwt;

import static org.assertj.core.api.Assertions.assertThat;

import com.oshikatsu.component.Constants;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

  private static final String ISSUER = "oshikatsu-auth";
  private static final String SECRET = "test-secret-test-secret-test-secret-1234";
  private static final long EXPIRES_SECONDS = 3600L;

  private final JwtService jwtService = new JwtService(ISSUER, SECRET, EXPIRES_SECONDS);

  private Claims parse(String token) {
    return Jwts.parser()
        .verifyWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
        .requireIssuer(ISSUER)
        .build()
        .parseSignedClaims(token)
        .getPayload();
  }

  @Test
  void issueToken_setsSubjectIssuerAndCustomClaims() {
    var subject = UUID.randomUUID().toString();
    var token = jwtService.issueToken(subject, Map.of(
        Constants.JWT_CLAIM_EMAIL, "user@example.com",
        Constants.JWT_CLAIM_ROLES, Constants.ROLE_USER
    ));

    var claims = parse(token);
    assertThat(claims.getSubject()).isEqualTo(subject);
    assertThat(claims.getIssuer()).isEqualTo(ISSUER);
    assertThat(claims.get(Constants.JWT_CLAIM_EMAIL, String.class)).isEqualTo("user@example.com");
    assertThat(claims.get(Constants.JWT_CLAIM_ROLES, String.class)).isEqualTo(Constants.ROLE_USER);
  }

  @Test
  void issueToken_setsExpirationBasedOnConfiguredSeconds() {
    var before = Instant.now();
    var token = jwtService.issueToken("subject", Map.of());
    var after = Instant.now();

    var claims = parse(token);
    var expiration = claims.getExpiration().toInstant();
    assertThat(expiration)
        .isAfterOrEqualTo(before.plusSeconds(EXPIRES_SECONDS).minusSeconds(1))
        .isBeforeOrEqualTo(after.plusSeconds(EXPIRES_SECONDS).plusSeconds(1));
  }

  @Test
  void issueToken_signatureIsRejectedWithDifferentKey() {
    var token = jwtService.issueToken("subject", Map.of());
    var otherKey = Keys.hmacShaKeyFor(
        "another-secret-another-secret-another-secret".getBytes(StandardCharsets.UTF_8));

    var parser = Jwts.parser().verifyWith(otherKey).build();
    org.junit.jupiter.api.Assertions.assertThrows(
        io.jsonwebtoken.JwtException.class,
        () -> parser.parseSignedClaims(token));
  }
}
