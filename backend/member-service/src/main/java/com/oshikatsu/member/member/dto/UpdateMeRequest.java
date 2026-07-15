package com.oshikatsu.member.member.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateMeRequest(
    @NotBlank @Size(max = 100) String nickname,
    @Size(max = 100) String favoriteMemberName,
    @Size(max = 500) String bio,
    @Size(max = 500) String profileImageUrl
) {}

