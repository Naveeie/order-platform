package com.example.auth.bootstrap;

import com.example.auth.model.User;
import com.example.auth.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Creates an ADMIN user on startup if it does not exist yet.
 * Needed because registration always creates plain USER accounts.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final String adminEmail;
    private final String adminPassword;

    public AdminBootstrap(UserRepository users,
                          PasswordEncoder passwordEncoder,
                          @Value("${app.bootstrap.admin-email}") String adminEmail,
                          @Value("${app.bootstrap.admin-password}") String adminPassword) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (users.findByEmail(adminEmail).isEmpty()) {
            users.save(new User(adminEmail, passwordEncoder.encode(adminPassword), "ADMIN"));
        }
    }
}
