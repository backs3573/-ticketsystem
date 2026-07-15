package com.oshikatsu.member.member;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MeApiIntegrationTest {

  private static final String ISSUER = "oshikatsu-auth";
  private static final String SECRET = "test-secret-test-secret-test-secret-1234";

  @Autowired MockMvc mvc;

  private String bearerFor(String userId) {
    return "Bearer " + Jwts.builder()
        .issuer(ISSUER)
        .subject(userId)
        .claim("roles", "ROLE_USER")
        .issuedAt(Date.from(Instant.now()))
        .expiration(Date.from(Instant.now().plusSeconds(600)))
        .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)), Jwts.SIG.HS256)
        .compact();
  }

  @Test
  void me_withoutToken_isRejected() throws Exception {
    mvc.perform(get("/api/me"))
        .andExpect(status().isForbidden());
  }

  @Test
  void me_withInvalidToken_isRejected() throws Exception {
    mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
        .andExpect(status().isForbidden());
  }

  @Test
  void me_withTokenSignedByWrongKey_isRejected() throws Exception {
    var wrongKeyToken = "Bearer " + Jwts.builder()
        .issuer(ISSUER)
        .subject("user-1")
        .issuedAt(Date.from(Instant.now()))
        .expiration(Date.from(Instant.now().plusSeconds(600)))
        .signWith(Keys.hmacShaKeyFor(
            "another-secret-another-secret-another-secret".getBytes(StandardCharsets.UTF_8)),
            Jwts.SIG.HS256)
        .compact();

    mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, wrongKeyToken))
        .andExpect(status().isForbidden());
  }

  @Test
  void me_firstAccess_createsDefaultProfile() throws Exception {
    var userId = UUID.randomUUID().toString();

    mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, bearerFor(userId)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.userId").value(userId))
        .andExpect(jsonPath("$.nickname").value("推し活ユーザー"))
        .andExpect(jsonPath("$.fanLevel").value("BRONZE"))
        .andExpect(jsonPath("$.ticketCount").value(0));
  }

  @Test
  void updateMe_updatesProfileFields() throws Exception {
    var userId = UUID.randomUUID().toString();
    var bearer = bearerFor(userId);

    mvc.perform(put("/api/me")
            .header(HttpHeaders.AUTHORIZATION, bearer)
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "nickname": "推しの民",
                  "favoriteMemberName": "山田花子",
                  "bio": "毎公演参戦してます",
                  "profileImageUrl": "https://example.com/me.png"
                }
                """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.nickname").value("推しの民"))
        .andExpect(jsonPath("$.favoriteMemberName").value("山田花子"))
        .andExpect(jsonPath("$.bio").value("毎公演参戦してます"))
        .andExpect(jsonPath("$.profileImageUrl").value("https://example.com/me.png"));

    mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.nickname").value("推しの民"))
        .andExpect(jsonPath("$.favoriteMemberName").value("山田花子"));
  }

  @Test
  void updateMe_rejectsBlankNickname() throws Exception {
    var userId = UUID.randomUUID().toString();

    mvc.perform(put("/api/me")
            .header(HttpHeaders.AUTHORIZATION, bearerFor(userId))
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"nickname": "", "favoriteMemberName": null, "bio": null, "profileImageUrl": null}
                """))
        .andExpect(status().isBadRequest());
  }
}
