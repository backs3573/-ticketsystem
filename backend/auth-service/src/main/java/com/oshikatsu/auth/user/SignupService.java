package com.oshikatsu.auth.user;

import com.oshikatsu.auth.UserService.SignupRequest;
import com.oshikatsu.auth.common.ErrorInfo;
import com.oshikatsu.component.Constants;
import com.oshikatsu.component.Userbean;
import org.springframework.dao.DataIntegrityViolationException;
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
    try {
      var saved = users.save(new UserAccount(req.email(), hash, Constants.ROLE_USER));
      return new Userbean(saved.getUuid(), saved.getEmail());
    } catch (DataIntegrityViolationException e) {
      // existsByEmail のチェック後に同一メールが挿入された場合（同時リクエスト）
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ErrorInfo.EMAIL_ALREADY_USED);
    }
  }
}
