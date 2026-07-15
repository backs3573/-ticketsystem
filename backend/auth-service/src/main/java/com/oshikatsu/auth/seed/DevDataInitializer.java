package com.oshikatsu.auth.seed;

import com.oshikatsu.auth.user.UserAccount;
import com.oshikatsu.auth.user.UserAccountRepository;
import com.oshikatsu.component.Constants;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@Profile("dev")
public class DevDataInitializer implements ApplicationRunner {
  private final UserAccountRepository users;
  private final PasswordEncoder passwordEncoder;

  public DevDataInitializer(UserAccountRepository users, PasswordEncoder passwordEncoder) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (users.existsByEmail(Constants.DEMO_EMAIL)) return;
    users.save(new UserAccount(
        Constants.DEMO_EMAIL,
        passwordEncoder.encode(Constants.DEMO_PASSWORD),
        Constants.ROLE_USER
    ));
  }
}

