package com.oshikatsu.component;

import com.oshikatsu.auth.user.UserAccount;

public record Userbean(Long id, String email) {

  public static final String CLAIM_EMAIL = "email";
  public static final String CLAIM_ROLES = "roles";

  public static Userbean from(UserAccount account) {
    return new Userbean(account.getId(), account.getEmail());
  }
}
