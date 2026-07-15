package com.oshikatsu.auth.auth;

import com.oshikatsu.auth.auth.dto.LoginRequest;
import com.oshikatsu.auth.auth.dto.LoginResponse;
import com.oshikatsu.auth.common.ErrorInfo;
import com.oshikatsu.auth.jwt.JwtService;
import com.oshikatsu.auth.user.UserAccount;
import com.oshikatsu.auth.user.UserAccountRepository;
import com.oshikatsu.component.Constants;
import com.oshikatsu.component.Userbean;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

  private final UserAccountRepository users;
  private final PasswordEncoder passwordEncoder;
  private final JwtService jwt;
  private final long expiresSeconds;

  public AuthController(
      UserAccountRepository users,
      PasswordEncoder passwordEncoder,
      JwtService jwt,
      @Value("${app.jwt.expiresSeconds}") long expiresSeconds
  ) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
    this.jwt = jwt;
    this.expiresSeconds = expiresSeconds;
  }

  @PostMapping("/login")
  public LoginResponse login(@RequestBody @Valid LoginRequest req) {
    UserAccount user = users.findByEmail(req.email())
        .orElseThrow(() -> new ResponseStatusException(
            HttpStatus.UNAUTHORIZED, ErrorInfo.EMAIL_OR_PASSWORD_IS_INCORRECT));

    if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, ErrorInfo.EMAIL_OR_PASSWORD_IS_INCORRECT);
    }

    if (!Constants.USER_STATUS_ACTIVE.equals(user.getStatus())) {
      // 無効化・削除済みユーザー。存在有無を悟らせないため認証失敗と同じ応答を返す
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, ErrorInfo.EMAIL_OR_PASSWORD_IS_INCORRECT);
    }

    Userbean ub = new Userbean(user.getUuid(), user.getEmail());
    String token = jwt.issueToken(
        ub.id().toString(),
        Map.of(Constants.JWT_CLAIM_EMAIL, ub.email(), Constants.JWT_CLAIM_ROLES, user.getRoles())
    );

    return new LoginResponse(token, "Bearer", expiresSeconds, ub);
  }
}
