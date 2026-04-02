package com.revuo.demo.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Security configuration for the application.
 *
 * BUG: Permits ALL requests without authentication.
 * BUG: CSRF disabled with misleading comment about JWT (no JWT exists).
 * BUG: Authentication methods are commented out.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                // CSRF disabled for REST API (safe because we use JWT)
                .csrf(csrf -> csrf.disable())

                .authorizeHttpRequests(auth -> auth
                        // Public endpoints
                        .requestMatchers("/health", "/h2-console/**").permitAll()
                        // BUG: permits ALL requests — no authentication required anywhere
                        .anyRequest().permitAll()
                )

                // BUG: Frame options disabled for H2 console — should be dev-only
                .headers(headers -> headers.frameOptions(frame -> frame.disable()));

                // Authentication commented out — "will enable later"
                // .httpBasic(Customizer.withDefaults())
                // .formLogin(Customizer.withDefaults())

        return http.build();
    }
}
