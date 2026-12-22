package com.example.auth.bootstrap;

import com.example.auth.model.User;
import com.example.auth.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Creates the account order-service uses for background work, such as the sweeper that finishes stuck
 * orders. It has the SERVICE role and can only be created here, never through registration.
 */
@Component
public class ServiceAccountBootstrap implements ApplicationRunner {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final String serviceEmail;
    private final String servicePassword;

    public ServiceAccountBootstrap(UserRepository users,
                                   PasswordEncoder passwordEncoder,
                                   @Value("${app.bootstrap.service-email}") String serviceEmail,
                                   @Value("${app.bootstrap.service-password}") String servicePassword) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.serviceEmail = serviceEmail;
        this.servicePassword = servicePassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (users.findByEmail(serviceEmail).isEmpty()) {
            users.save(new User(serviceEmail, passwordEncoder.encode(servicePassword), "SERVICE"));
        }
    }
}
