package com.oshikatsu.auth.common;

public final class ErrorInfo {
  public static final String EMAIL_ALREADY_USED = "メールアドレスは既に使用されています";
  public static final String EMAIL_OR_PASSWORD_IS_INCORRECT = "メールまたはパスワードが違います";
  public static final String PASSWORD_RESET_TOKEN_INVALID = "トークンが無効か、有効期限が切れています";

  private ErrorInfo() {}
}
