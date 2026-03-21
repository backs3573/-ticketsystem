package com.oshikatsu.auth.user;

import jakarta.persistence.*;

@Entity
@Table(name = "user_accounts", uniqueConstraints = {
    @UniqueConstraint(name = "uk_user_accounts_email", columnNames = {"email"})
})
public class UserAccount {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 255)
  private String email;

  @Column(nullable = false, length = 255)
  private String passwordHash;

  @Column(nullable = false, length = 255)
  private String roles; // 例: "ROLE_USER"

  protected UserAccount() {}

  public UserAccount(String email, String passwordHash, String roles) {
    this.email = email;
    this.passwordHash = passwordHash;
    this.roles = roles;
  }

  public Long getId() {
    return id;
  }

  public String getEmail() {
    return email;
  }

  public String getPasswordHash() {
    return passwordHash;
  }

  public String getRoles() {
    return roles;
  }
}

