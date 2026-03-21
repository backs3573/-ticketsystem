package com.oshikatsu.auth.seed;

import com.oshikatsu.auth.user.UserAccount;
import com.oshikatsu.auth.user.UserAccountRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DevDataInitializer implements ApplicationRunner {
  private final UserAccountRepository users;
  private final PasswordEncoder passwordEncoder;

  public DevDataInitializer(UserAccountRepository users, PasswordEncoder passwordEncoder) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (users.existsByEmail("demo@example.com")) return;
    users.save(new UserAccount(
        "demo@example.com",
        passwordEncoder.encode("password"),
        "ROLE_USER"
    ));
  }
}

