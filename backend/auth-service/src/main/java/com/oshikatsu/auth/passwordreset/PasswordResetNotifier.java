package com.oshikatsu.auth.passwordreset;

/**
 * パスワード再設定トークンをユーザーへ届ける通知手段の抽象。
 * 本番ではメール送信実装（SES / SendGrid 等）に差し替える。
 */
public interface PasswordResetNotifier {
  void sendResetLink(String email, String rawToken);
}
