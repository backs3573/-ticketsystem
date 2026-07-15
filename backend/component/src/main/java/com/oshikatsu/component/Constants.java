package com.oshikatsu.component;

public final class Constants {
  // JWT Claims
  public static final String JWT_CLAIM_EMAIL = "email";
  public static final String JWT_CLAIM_ROLES = "roles";

  // User Status
  public static final String USER_STATUS_ACTIVE = "ACTIVE";
  public static final String USER_STATUS_INACTIVE = "INACTIVE";
  public static final String USER_STATUS_DELETED = "DELETED";

  // User Roles
  public static final String ROLE_USER = "ROLE_USER";
  public static final String ROLE_ADMIN = "ROLE_ADMIN";

  // Seed Data
  public static final String DEMO_EMAIL = "demo@example.com";
  public static final String DEMO_PASSWORD = "password";

  // Member Profile Defaults
  public static final String DEFAULT_DISPLAY_NAME = "推し活ユーザー";
  public static final String FAN_LEVEL_BRONZE = "BRONZE";
  public static final String FAN_LEVEL_SILVER = "SILVER";
  public static final String FAN_LEVEL_GOLD = "GOLD";
  public static final String FAN_LEVEL_PLATINUM = "PLATINUM";

  // Event Status
  public static final String EVENT_STATUS_UPCOMING = "UPCOMING";
  public static final String EVENT_STATUS_ONGOING = "ONGOING";
  public static final String EVENT_STATUS_CLOSED = "CLOSED";
  public static final String EVENT_STATUS_CANCELLED = "CANCELLED";

  // Ticket Type Status
  public static final String TICKET_STATUS_AVAILABLE = "AVAILABLE";
  public static final String TICKET_STATUS_SOLD_OUT = "SOLD_OUT";
  public static final String TICKET_STATUS_HIDDEN = "HIDDEN";
  public static final String TICKET_STATUS_CANCELLED = "CANCELLED";

  // Reservation Status
  public static final String RESERVATION_STATUS_RESERVED = "RESERVED";
  public static final String RESERVATION_STATUS_CONFIRMED = "CONFIRMED";
  public static final String RESERVATION_STATUS_CANCELLED = "CANCELLED";
  public static final String RESERVATION_STATUS_EXPIRED = "EXPIRED";

  // Reservation Expiration (minutes)
  public static final long RESERVATION_EXPIRATION_MINUTES = 10L;

  // Password Constraints
  public static final int PASSWORD_MIN_LENGTH = 12;

  // Password Reset
  public static final long PASSWORD_RESET_TOKEN_EXPIRES_MINUTES = 30L;
  public static final int PASSWORD_RESET_TOKEN_BYTE_LENGTH = 32;
  public static final String HASH_ALGORITHM_SHA256 = "SHA-256";

  private Constants() {}
}
