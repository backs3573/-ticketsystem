package com.oshikatsu.auth.auth;

import com.oshikatsu.auth.auth.dto.LoginRequest;
import com.oshikatsu.auth.auth.dto.LoginResponse;
import com.oshikatsu.auth.jwt.JwtService;
import com.oshikatsu.auth.user.UserAccountRepository;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

 

  @PostMapping("/login")
  public LoginResponse login(@RequestBody @Valid LoginRequest req) {
    var user = users.findByEmail(req.email())
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "メールまたはパスワードが違います"));

    if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "メールまたはパスワードが違います");
    }

    var token = jwt.issueToken(
        user.getId().toString(),
        Map.of("email", user.getEmail(), "roles", user.getRoles())
    );

    return new LoginResponse(token, "Bearer", expiresSeconds);
  }
}

