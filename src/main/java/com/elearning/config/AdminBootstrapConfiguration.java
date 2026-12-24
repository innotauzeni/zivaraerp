package com.elearning.config;

import com.elearning.user.service.AdminBootstrapService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AdminBootstrapConfiguration {

    @Bean
    @ConditionalOnProperty(prefix = "app.admin-bootstrap", name = "enabled", havingValue = "true")
    CommandLineRunner createInitialAdmin(AdminBootstrapService adminBootstrapService,
                                         @Value("${app.admin-bootstrap.email:}") String email,
                                         @Value("${app.admin-bootstrap.password:}") String password,
                                         @Value("${app.admin-bootstrap.full-name:E-Learning Admin}") String fullName) {
        return args -> adminBootstrapService.createInitialAdmin(email, password, fullName);
    }
}
