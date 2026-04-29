package com.oshikatsu.auth.user;

import com.oshikatsu.auth.UserService.SignupRequest;
import com.oshikatsu.auth.common.ErrorInfo;
import com.oshikatsu.component.Userbean;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SignupService {

  private final UserAccountRepository users;
  private final PasswordEncoder passwordEncoder;

  public SignupService(UserAccountRepository users, PasswordEncoder passwordEncoder) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
  }

  public Userbean register(SignupRequest req) {
    if (users.existsByEmail(req.email())) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ErrorInfo.EMAIL_ALREADY_USED);
    }
    var hash = passwordEncoder.encode(req.password());
    var saved = users.save(new UserAccount(req.email(), hash, "ROLE_USER"));
    return Userbean.from(saved);
  }
}
