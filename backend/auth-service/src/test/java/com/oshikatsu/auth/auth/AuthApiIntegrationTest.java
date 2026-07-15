package com.oshikatsu.auth.auth;

import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.oshikatsu.auth.user.UserAccount;
import com.oshikatsu.auth.user.UserAccountRepository;
import com.oshikatsu.component.Constants;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthApiIntegrationTest {

  private static final String VALID_PASSWORD = "very-long-password-123";

  @Autowired MockMvc mvc;
  @Autowired UserAccountRepository users;
  @Autowired PasswordEncoder passwordEncoder;

  private String signupJson(String email, String password) {
    return """
        {"email":"%s","password":"%s"}
        """.formatted(email, password);
  }

  @Test
  void signup_createsUserAndReturnsPublicId() throws Exception {
    mvc.perform(post("/api/auth/signup")
            .contentType(MediaType.APPLICATION_JSON)
            .content(signupJson("signup-ok@example.com", VALID_PASSWORD)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.user.email").value("signup-ok@example.com"))
        .andExpect(jsonPath("$.user.id", not(emptyOrNullString())));
  }

  @Test
  void signup_rejectsDuplicateEmail() throws Exception {
    mvc.perform(post("/api/auth/signup")
            .contentType(MediaType.APPLICATION_JSON)
            .content(signupJson("dup@example.com", VALID_PASSWORD)))
        .andExpect(status().isOk());

    mvc.perform(post("/api/auth/signup")
            .contentType(MediaType.APPLICATION_JSON)
            .content(signupJson("dup@example.com", VALID_PASSWORD)))
        .andExpect(status().isBadRequest());
  }

  @Test
  void signup_rejectsTooShortPassword() throws Exception {
    mvc.perform(post("/api/auth/signup")
            .contentType(MediaType.APPLICATION_JSON)
            .content(signupJson("short-pw@example.com", "short")))
        .andExpect(status().isBadRequest());
  }

  @Test
  void signup_rejectsInvalidEmail() throws Exception {
    mvc.perform(post("/api/auth/signup")
            .contentType(MediaType.APPLICATION_JSON)
            .content(signupJson("not-an-email", VALID_PASSWORD)))
        .andExpect(status().isBadRequest());
  }

  @Test
  void login_returnsTokenForValidCredentials() throws Exception {
    mvc.perform(post("/api/auth/signup")
            .contentType(MediaType.APPLICATION_JSON)
            .content(signupJson("login-ok@example.com", VALID_PASSWORD)))
        .andExpect(status().isOk());

    mvc.perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content(signupJson("login-ok@example.com", VALID_PASSWORD)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accessToken", not(emptyOrNullString())))
        .andExpect(jsonPath("$.tokenType").value("Bearer"))
        .andExpect(jsonPath("$.expiresInSeconds").value(3600))
        .andExpect(jsonPath("$.user.email").value("login-ok@example.com"));
  }

  @Test
  void login_rejectsWrongPassword() throws Exception {
    mvc.perform(post("/api/auth/signup")
            .contentType(MediaType.APPLICATION_JSON)
            .content(signupJson("wrong-pw@example.com", VALID_PASSWORD)))
        .andExpect(status().isOk());

    mvc.perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content(signupJson("wrong-pw@example.com", "totally-wrong-password")))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void login_rejectsUnknownEmail() throws Exception {
    mvc.perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content(signupJson("nobody@example.com", VALID_PASSWORD)))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void login_rejectsInactiveUser() throws Exception {
    var user = new UserAccount(
        "inactive@example.com",
        passwordEncoder.encode(VALID_PASSWORD),
        Constants.ROLE_USER);
    user.setStatus(Constants.USER_STATUS_INACTIVE);
    users.save(user);

    mvc.perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content(signupJson("inactive@example.com", VALID_PASSWORD)))
        .andExpect(status().isUnauthorized());
  }
}
