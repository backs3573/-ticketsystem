package com.oshikatsu.member.member.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record MeResponse(
    String userId,
    String nickname,
    String favoriteMemberName,
    String bio,
    String profileImageUrl,
    String fanLevel,
    BigDecimal totalSpentAmount,
    Integer ticketCount,
    Instant createdAt,
    Instant updatedAt
) {}

