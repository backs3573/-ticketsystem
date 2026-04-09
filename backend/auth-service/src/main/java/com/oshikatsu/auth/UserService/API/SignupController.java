package com.oshikatsu.auth.UserService.API;

import com.oshikatsu.auth.UserService.SignupRequest;
import com.oshikatsu.auth.user.SignupService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class SignupController {

  private final SignupService signupService;

  public SignupController(SignupService signupService) {
    this.signupService = signupService;
  }

  @PostMapping("/signup")
  public SignupResponse signup(@RequestBody @Valid SignupRequest req) {
    return new SignupResponse(signupService.register(req));
  }
}
