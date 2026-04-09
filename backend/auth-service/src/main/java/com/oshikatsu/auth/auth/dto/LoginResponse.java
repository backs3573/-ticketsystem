package com.oshikatsu.auth.auth.dto;

import com.oshikatsu.component.Userbean;

public record LoginResponse(
    String accessToken,
    String tokenType,
    long expiresInSeconds,
    Userbean user
) {}
