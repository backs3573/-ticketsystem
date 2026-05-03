package com.oshikatsu.member.member.dto;

import java.time.Instant;

public record MeResponse(
    String userId,
    String displayName,
    String favoriteArtist,
    Instant createdAt
) {}

