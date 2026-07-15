package com.oshikatsu.auth.passwordreset;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 開発用の通知実装。メール基盤が未導入のため、再設定URLをログに出力する。
 * 本番導入時は PasswordResetNotifier のメール実装 Bean を追加し、こちらを無効化する。
 */
@Component
public class LoggingPasswordResetNotifier implements PasswordResetNotifier {

  private static final Logger log = LoggerFactory.getLogger(LoggingPasswordResetNotifier.class);

  private final String resetUrlBase;

  public LoggingPasswordResetNotifier(@Value("${app.passwordReset.resetUrlBase}") String resetUrlBase) {
    this.resetUrlBase = resetUrlBase;
  }

  @Override
  public void sendResetLink(String email, String rawToken) {
    // 開発用: 実運用ではトークンをログに残してはならない
    log.info("[DEV] password reset link for {}: {}?token={}", email, resetUrlBase, rawToken);
  }
}
