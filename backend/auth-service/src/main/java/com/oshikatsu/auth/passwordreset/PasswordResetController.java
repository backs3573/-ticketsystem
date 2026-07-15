package com.oshikatsu.auth.passwordreset;

import com.oshikatsu.auth.common.MessageInfo;
import com.oshikatsu.auth.passwordreset.dto.PasswordResetConfirmRequest;
import com.oshikatsu.auth.passwordreset.dto.PasswordResetRequest;
import com.oshikatsu.auth.passwordreset.dto.PasswordResetResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth/password-reset")
public class PasswordResetController {

  private final PasswordResetService passwordResetService;

  public PasswordResetController(PasswordResetService passwordResetService) {
    this.passwordResetService = passwordResetService;
  }

  /** メールアドレスの存在有無に関わらず常に 202 を返す（列挙攻撃対策） */
  @PostMapping("/request")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public PasswordResetResponse request(@RequestBody @Valid PasswordResetRequest req) {
    passwordResetService.requestReset(req.email());
    return new PasswordResetResponse(MessageInfo.PASSWORD_RESET_MAIL_SENT);
  }

  @PostMapping("/confirm")
  public PasswordResetResponse confirm(@RequestBody @Valid PasswordResetConfirmRequest req) {
    passwordResetService.confirmReset(req.token(), req.newPassword());
    return new PasswordResetResponse(MessageInfo.PASSWORD_RESET_COMPLETED);
  }
}
