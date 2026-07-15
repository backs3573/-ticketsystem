package com.oshikatsu.auth.passwordreset.dto;

import com.oshikatsu.component.Constants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordResetConfirmRequest(
    @NotBlank String token,
    @NotBlank @Size(min = Constants.PASSWORD_MIN_LENGTH) String newPassword
) {}
