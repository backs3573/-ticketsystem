package com.oshikatsu.component;

import java.util.UUID;

public record Userbean(UUID id, String email) {

  public static <T> Userbean from(T account) {
    if (account instanceof com.oshikatsu.auth.user.UserAccount) {
      com.oshikatsu.auth.user.UserAccount ua = (com.oshikatsu.auth.user.UserAccount) account;
      return new Userbean(ua.getUuid(), ua.getEmail());
    }
    throw new IllegalArgumentException("Unsupported account type");
  }
}
