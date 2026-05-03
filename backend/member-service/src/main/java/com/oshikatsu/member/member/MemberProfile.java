package com.oshikatsu.member.member;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "member_profiles", uniqueConstraints = {
    @UniqueConstraint(name = "uk_member_profiles_user_id", columnNames = {"userId"})
})
public class MemberProfile {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 64)
  private String userId;

  @Column(nullable = false, length = 100)
  private String displayName;

  @Column(nullable = true, length = 100)
  private String favoriteArtist;

  @Column(nullable = false)
  private Instant createdAt;

  protected MemberProfile() {}

  public MemberProfile(String userId, String displayName, String favoriteArtist) {
    this.userId = userId;
    this.displayName = displayName;
    this.favoriteArtist = favoriteArtist;
    this.createdAt = Instant.now();
  }

  public Long getId() {
    return id;
  }

  public String getUserId() {
    return userId;
  }

  public String getDisplayName() {
    return displayName;
  }

  public void setDisplayName(String displayName) {
    this.displayName = displayName;
  }

  public String getFavoriteArtist() {
    return favoriteArtist;
  }

  public void setFavoriteArtist(String favoriteArtist) {
    this.favoriteArtist = favoriteArtist;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}

