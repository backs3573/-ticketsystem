package com.oshikatsu.auth.user;

import com.oshikatsu.component.Constants;
import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "users", uniqueConstraints = {
    @UniqueConstraint(name = "uk_users_email", columnNames = {"email"})
})
public class UserAccount {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true)
  private UUID uuid;

  @Column(nullable = false, length = 255, unique = true)
  private String email;

  @Column(nullable = false, length = 255)
  private String passwordHash;

  @Column(nullable = false, length = 50)
  private String status;

  @Column(nullable = false, length = 255)
  private String roles;

  protected UserAccount() {}

  public UserAccount(String email, String passwordHash, String roles) {
    this.uuid = UUID.randomUUID();
    this.email = email;
    this.passwordHash = passwordHash;
    this.roles = roles;
    this.status = Constants.USER_STATUS_ACTIVE;
  }

  public Long getId() {
    return id;
  }

  public UUID getUuid() {
    return uuid;
  }

  public String getEmail() {
    return email;
  }

  public String getPasswordHash() {
    return passwordHash;
  }

  public void setPasswordHash(String passwordHash) {
    this.passwordHash = passwordHash;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public String getRoles() {
    return roles;
  }
}

