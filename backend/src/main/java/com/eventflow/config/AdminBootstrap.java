package com.eventflow.config;

import com.eventflow.domain.Role;
import com.eventflow.domain.User;
import com.eventflow.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Ensures an ADMIN account exists when ADMIN_EMAIL and ADMIN_PASSWORD are set.
 * Restarting with a new password updates the existing admin instead of creating
 * a duplicate.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AppProperties properties;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public AdminBootstrap(AppProperties properties, UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        AppProperties.Admin admin = properties.admin();
        if (admin == null || !StringUtils.hasText(admin.email()) || !StringUtils.hasText(admin.password())) {
            log.info("Admin bootstrap skipped: ADMIN_EMAIL and ADMIN_PASSWORD are not both set");
            return;
        }
        String email = admin.email().trim().toLowerCase();
        User user = userRepository.findByEmailIgnoreCase(email).orElseGet(User::new);
        boolean isNew = user.getId() == null;
        user.setEmail(email);
        if (isNew) {
            user.setFullName("EventFlow Admin");
        }
        user.setRole(Role.ADMIN);
        user.setPasswordHash(passwordEncoder.encode(admin.password()));
        userRepository.save(user);
        log.info("{} admin account {}", isNew ? "Created" : "Updated", email);
    }
}
