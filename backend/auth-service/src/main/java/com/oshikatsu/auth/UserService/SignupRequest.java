package com.oshikatsu.auth.UserService;


import com.oshikatsu.component.Constants;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SignupRequest(
    @Email @NotBlank String email,
    @NotBlank @Size(min = Constants.PASSWORD_MIN_LENGTH) String password
) {}
