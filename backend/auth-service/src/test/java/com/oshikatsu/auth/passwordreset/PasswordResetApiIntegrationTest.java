package com.oshikatsu.auth.passwordreset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.oshikatsu.auth.user.UserAccount;
import com.oshikatsu.auth.user.UserAccountRepository;
import com.oshikatsu.component.Constants;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PasswordResetApiIntegrationTest {

  private static final String OLD_PASSWORD = "old-password-12345";
  private static final String NEW_PASSWORD = "new-password-12345";

  @TestConfiguration
  static class CapturingNotifierConfig {
    static final AtomicReference<String> lastToken = new AtomicReference<>();

    @Bean
    @Primary
    PasswordResetNotifier capturingNotifier() {
      return (email, rawToken) -> lastToken.set(rawToken);
    }
  }

  @Autowired MockMvc mvc;
  @Autowired UserAccountRepository users;
  @Autowired PasswordResetTokenRepository tokens;
  @Autowired PasswordEncoder passwordEncoder;

  private UserAccount createActiveUser(String email) {
    return users.save(new UserAccount(email, passwordEncoder.encode(OLD_PASSWORD), Constants.ROLE_USER));
  }

  private String requestJson(String email) {
    return """
        {"email":"%s"}
        """.formatted(email);
  }

  private String confirmJson(String token, String newPassword) {
    return """
        {"token":"%s","newPassword":"%s"}
        """.formatted(token, newPassword);
  }

  private String requestTokenFor(String email) throws Exception {
    mvc.perform(post("/api/auth/password-reset/request")
            .contentType(MediaType.APPLICATION_JSON)
            .content(requestJson(email)))
        .andExpect(status().isAccepted());
    return CapturingNotifierConfig.lastToken.get();
  }

  @Test
  void request_returnsAcceptedForUnknownEmail() throws Exception {
    mvc.perform(post("/api/auth/password-reset/request")
            .contentType(MediaType.APPLICATION_JSON)
            .content(requestJson("no-such-user@example.com")))
        .andExpect(status().isAccepted());
  }

  @Test
  void request_doesNotIssueTokenForInactiveUser() throws Exception {
    var user = createActiveUser("reset-inactive@example.com");
    user.setStatus(Constants.USER_STATUS_INACTIVE);
    users.save(user);

    mvc.perform(post("/api/auth/password-reset/request")
            .contentType(MediaType.APPLICATION_JSON)
            .content(requestJson("reset-inactive@example.com")))
        .andExpect(status().isAccepted());

    assertThat(tokens.findAll())
        .noneMatch(t -> t.getUserId().equals(user.getId()));
  }

  @Test
  void confirm_resetsPasswordWithValidToken() throws Exception {
    createActiveUser("reset-ok@example.com");
    String token = requestTokenFor("reset-ok@example.com");

    mvc.perform(post("/api/auth/password-reset/confirm")
            .contentType(MediaType.APPLICATION_JSON)
            .content(confirmJson(token, NEW_PASSWORD)))
        .andExpect(status().isOk());

    // 新パスワードでログインできる
    mvc.perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"email":"reset-ok@example.com","password":"%s"}
                """.formatted(NEW_PASSWORD)))
        .andExpect(status().isOk());

    // 旧パスワードではログインできない
    mvc.perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"email":"reset-ok@example.com","password":"%s"}
                """.formatted(OLD_PASSWORD)))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void confirm_rejectsReusedToken() throws Exception {
    createActiveUser("reset-reuse@example.com");
    String token = requestTokenFor("reset-reuse@example.com");

    mvc.perform(post("/api/auth/password-reset/confirm")
            .contentType(MediaType.APPLICATION_JSON)
            .content(confirmJson(token, NEW_PASSWORD)))
        .andExpect(status().isOk());

    mvc.perform(post("/api/auth/password-reset/confirm")
            .contentType(MediaType.APPLICATION_JSON)
            .content(confirmJson(token, "another-password-123")))
        .andExpect(status().isBadRequest());
  }

  @Test
  void confirm_rejectsUnknownToken() throws Exception {
    mvc.perform(post("/api/auth/password-reset/confirm")
            .contentType(MediaType.APPLICATION_JSON)
            .content(confirmJson("totally-unknown-token", NEW_PASSWORD)))
        .andExpect(status().isBadRequest());
  }

  @Test
  void confirm_rejectsExpiredToken() throws Exception {
    var user = createActiveUser("reset-expired@example.com");
    String token = requestTokenFor("reset-expired@example.com");

    // 有効期限を過去に書き換える
    var stored = tokens.findAll().stream()
        .filter(t -> t.getUserId().equals(user.getId()))
        .findFirst().orElseThrow();
    org.springframework.test.util.ReflectionTestUtils.setField(
        stored, "expiresAt", LocalDateTime.now().minusMinutes(1));
    tokens.save(stored);

    mvc.perform(post("/api/auth/password-reset/confirm")
            .contentType(MediaType.APPLICATION_JSON)
            .content(confirmJson(token, NEW_PASSWORD)))
        .andExpect(status().isBadRequest());
  }

  @Test
  void confirm_rejectsTooShortNewPassword() throws Exception {
    createActiveUser("reset-short@example.com");
    String token = requestTokenFor("reset-short@example.com");

    mvc.perform(post("/api/auth/password-reset/confirm")
            .contentType(MediaType.APPLICATION_JSON)
            .content(confirmJson(token, "short")))
        .andExpect(status().isBadRequest());
  }

  @Test
  void request_invalidatesPreviousToken() throws Exception {
    createActiveUser("reset-rotate@example.com");
    String firstToken = requestTokenFor("reset-rotate@example.com");
    String secondToken = requestTokenFor("reset-rotate@example.com");

    // 古いトークンは無効
    mvc.perform(post("/api/auth/password-reset/confirm")
            .contentType(MediaType.APPLICATION_JSON)
            .content(confirmJson(firstToken, NEW_PASSWORD)))
        .andExpect(status().isBadRequest());

    // 最新トークンは有効
    mvc.perform(post("/api/auth/password-reset/confirm")
            .contentType(MediaType.APPLICATION_JSON)
            .content(confirmJson(secondToken, NEW_PASSWORD)))
        .andExpect(status().isOk());
  }
}
