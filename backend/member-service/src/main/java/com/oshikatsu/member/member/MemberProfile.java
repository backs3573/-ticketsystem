package com.oshikatsu.member.member;

import com.oshikatsu.component.Constants;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "user_profiles", uniqueConstraints = {
    @UniqueConstraint(name = "uk_user_profiles_user_id", columnNames = {"userId"})
})
public class MemberProfile {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true, length = 36)
  private String userId;

  @Column(nullable = false, length = 100)
  private String nickname;

  @Column(nullable = true, length = 100)
  private String favoriteMemberName;

  @Column(columnDefinition = "TEXT")
  private String bio;

  @Column(nullable = true, length = 500)
  private String profileImageUrl;

  @Column(nullable = false, length = 50)
  private String fanLevel;

  @Column(nullable = true, length = 100)
  private String fanbaseCategory;

  @Column(nullable = false, precision = 10, scale = 2)
  private BigDecimal totalSpentAmount;

  @Column(nullable = false)
  private Integer ticketCount;

  @Column(nullable = false)
  private Instant createdAt;

  @Column(nullable = false)
  private Instant updatedAt;

  protected MemberProfile() {}

  public MemberProfile(String userId, String nickname, String favoriteMemberName) {
    this.userId = userId;
    this.nickname = nickname;
    this.favoriteMemberName = favoriteMemberName;
    this.fanLevel = Constants.FAN_LEVEL_BRONZE;
    this.totalSpentAmount = BigDecimal.ZERO;
    this.ticketCount = 0;
    this.createdAt = Instant.now();
    this.updatedAt = Instant.now();
  }

  public Long getId() {
    return id;
  }

  public String getUserId() {
    return userId;
  }

  public String getNickname() {
    return nickname;
  }

  public void setNickname(String nickname) {
    this.nickname = nickname;
    this.updatedAt = Instant.now();
  }

  public String getFavoriteMemberName() {
    return favoriteMemberName;
  }

  public void setFavoriteMemberName(String favoriteMemberName) {
    this.favoriteMemberName = favoriteMemberName;
    this.updatedAt = Instant.now();
  }

  public String getBio() {
    return bio;
  }

  public void setBio(String bio) {
    this.bio = bio;
    this.updatedAt = Instant.now();
  }

  public String getProfileImageUrl() {
    return profileImageUrl;
  }

  public void setProfileImageUrl(String profileImageUrl) {
    this.profileImageUrl = profileImageUrl;
    this.updatedAt = Instant.now();
  }

  public String getFanLevel() {
    return fanLevel;
  }

  public void setFanLevel(String fanLevel) {
    this.fanLevel = fanLevel;
    this.updatedAt = Instant.now();
  }

  public String getFanbaseCategory() {
    return fanbaseCategory;
  }

  public void setFanbaseCategory(String fanbaseCategory) {
    this.fanbaseCategory = fanbaseCategory;
    this.updatedAt = Instant.now();
  }

  public BigDecimal getTotalSpentAmount() {
    return totalSpentAmount;
  }

  public void setTotalSpentAmount(BigDecimal totalSpentAmount) {
    this.totalSpentAmount = totalSpentAmount;
    this.updatedAt = Instant.now();
  }

  public Integer getTicketCount() {
    return ticketCount;
  }

  public void setTicketCount(Integer ticketCount) {
    this.ticketCount = ticketCount;
    this.updatedAt = Instant.now();
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }
}

