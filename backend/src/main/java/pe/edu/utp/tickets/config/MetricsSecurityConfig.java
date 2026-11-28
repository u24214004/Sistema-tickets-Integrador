package pe.edu.utp.tickets.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Separate filter chain for the monitoring endpoints Prometheus scrapes.
 *
 * <p>Prometheus cannot obtain a user JWT, so it authenticates with HTTP Basic as the
 * {@code prometheus} user. The password comes from {@code METRICS_PASSWORD}; when it is
 * not set, the endpoints stay closed instead of falling back to public access.
 * Ordered before {@link SecurityConfig} so these paths never reach the JWT chain.
 */
@Configuration
public class MetricsSecurityConfig {

    static final String METRICS_USER = "prometheus";

    @Bean
    @Order(1)
    public SecurityFilterChain metricsSecurity(
            HttpSecurity http,
            @Value("${app.metrics.password:}") String password
    ) throws Exception {
        http.securityMatcher("/actuator/prometheus", "/actuator/info")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));

        if (password.isBlank()) {
            return http.authorizeHttpRequests(auth -> auth.anyRequest().denyAll()).build();
        }

        // Low cost factor on purpose: the secret is long and random, and Prometheus checks it every few seconds.
        var encoder = new BCryptPasswordEncoder(4);
        var users = new InMemoryUserDetailsManager(User.withUsername(METRICS_USER)
                .password(encoder.encode(password))
                .roles("METRICS")
                .build());
        var provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(encoder);

        return http
                .authenticationManager(new ProviderManager(provider))
                .authorizeHttpRequests(auth -> auth.anyRequest().hasRole("METRICS"))
                .httpBasic(Customizer.withDefaults())
                .build();
    }
}
