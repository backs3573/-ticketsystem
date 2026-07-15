package com.oshikatsu.auth.passwordreset;

import com.oshikatsu.auth.common.ErrorInfo;
import com.oshikatsu.auth.user.UserAccount;
import com.oshikatsu.auth.user.UserAccountRepository;
import com.oshikatsu.component.Constants;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PasswordResetService {

  private final UserAccountRepository users;
  private final PasswordResetTokenRepository tokens;
  private final PasswordEncoder passwordEncoder;
  private final PasswordResetNotifier notifier;
  private final SecureRandom secureRandom = new SecureRandom();

  public PasswordResetService(
      UserAccountRepository users,
      PasswordResetTokenRepository tokens,
      PasswordEncoder passwordEncoder,
      PasswordResetNotifier notifier
  ) {
    this.users = users;
    this.tokens = tokens;
    this.passwordEncoder = passwordEncoder;
    this.notifier = notifier;
  }

  /**
   * 再設定トークンを発行して通知する。
   * メールアドレスの存在有無を外部に悟らせないため、未登録・無効ユーザーでも例外は投げない。
   */
  @Transactional
  public void requestReset(String email) {
    users.findByEmail(email)
        .filter(user -> Constants.USER_STATUS_ACTIVE.equals(user.getStatus()))
        .ifPresent(this::issueToken);
  }

  private void issueToken(UserAccount user) {
    // 1ユーザーにつき有効トークンは常に1件（古いトークンは破棄）
    tokens.deleteByUserId(user.getId());

    String rawToken = generateRawToken();
    LocalDateTime expiresAt =
        LocalDateTime.now().plusMinutes(Constants.PASSWORD_RESET_TOKEN_EXPIRES_MINUTES);
    tokens.save(new PasswordResetToken(user.getId(), hashToken(rawToken), expiresAt));

    notifier.sendResetLink(user.getEmail(), rawToken);
  }

  /** トークンを検証し、パスワードを再設定する。 */
  @Transactional
  public void confirmReset(String rawToken, String newPassword) {
    LocalDateTime now = LocalDateTime.now();

    PasswordResetToken token = tokens.findByTokenHash(hashToken(rawToken))
        .orElseThrow(this::invalidTokenException);

    if (token.isUsed() || token.isExpired(now)) {
      throw invalidTokenException();
    }

    UserAccount user = users.findById(token.getUserId())
        .filter(u -> Constants.USER_STATUS_ACTIVE.equals(u.getStatus()))
        .orElseThrow(this::invalidTokenException);

    user.setPasswordHash(passwordEncoder.encode(newPassword));
    token.markUsed(now);
  }

  private String generateRawToken() {
    byte[] bytes = new byte[Constants.PASSWORD_RESET_TOKEN_BYTE_LENGTH];
    secureRandom.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private String hashToken(String rawToken) {
    try {
      MessageDigest digest = MessageDigest.getInstance(Constants.HASH_ALGORITHM_SHA256);
      return HexFormat.of().formatHex(digest.digest(rawToken.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(Constants.HASH_ALGORITHM_SHA256 + " is not available", e);
    }
  }

  private ResponseStatusException invalidTokenException() {
    return new ResponseStatusException(
        HttpStatus.BAD_REQUEST, ErrorInfo.PASSWORD_RESET_TOKEN_INVALID);
  }
}
