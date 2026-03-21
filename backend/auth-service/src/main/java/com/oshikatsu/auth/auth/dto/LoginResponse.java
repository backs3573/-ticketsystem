package com.oshikatsu.auth.auth.dto;

public record LoginResponse(
    String accessToken,
    String tokenType,
    long expiresInSeconds
) {}

