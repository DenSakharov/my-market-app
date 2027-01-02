package ru.yandex.practicum.mymarket.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.userdetails.ReactiveUserDetailsService;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.RedirectServerAuthenticationSuccessHandler;
import org.springframework.security.web.server.authentication.logout.DelegatingServerLogoutHandler;
import org.springframework.security.web.server.authentication.logout.RedirectServerLogoutSuccessHandler;
import org.springframework.security.web.server.authentication.logout.SecurityContextServerLogoutHandler;
import org.springframework.security.web.server.authentication.logout.WebSessionServerLogoutHandler;
import ru.yandex.practicum.mymarket.repository.UserRepository;
import org.springframework.security.web.server.csrf.XorServerCsrfTokenRequestAttributeHandler;

import java.net.URI;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public ReactiveUserDetailsService userDetailsService(
            UserRepository userRepository) {

        return username -> userRepository.findByUsername(username)
                .map(user -> User.withUsername(user.getUsername())
                        .password(user.getPasswordHash())
                        .roles("USER")
                        .disabled(!user.isEnabled())
                        .build());
    }

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(
            ServerHttpSecurity http) {

        var loginSuccessHandler =
                new RedirectServerAuthenticationSuccessHandler("/items");

        var logoutSuccessHandler =
                new RedirectServerLogoutSuccessHandler();

        logoutSuccessHandler.setLogoutSuccessUrl(
                URI.create("/login?logout"));

        var csrfTokenRequestHandler =
                new MultipartCsrfTokenRequestHandler();

        return http
                .csrf(csrf -> csrf
                        .csrfTokenRequestHandler(
                                csrfTokenRequestHandler))
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers("/login", "/register").permitAll()
                        .pathMatchers(HttpMethod.GET,
                                "/css/**",
                                "/js/**",
                                "/images/**").permitAll()
                        .pathMatchers("/items/new").authenticated()
                        .pathMatchers(HttpMethod.GET,
                                "/", "/items", "/items/**").permitAll()
                        .anyExchange().authenticated()
                )
                .formLogin(form -> form
                        .loginPage("/login")
                        .authenticationSuccessHandler(loginSuccessHandler)
                )
                .logout(logout -> logout
                        .logoutHandler(
                                new DelegatingServerLogoutHandler(
                                        new SecurityContextServerLogoutHandler(),
                                        new WebSessionServerLogoutHandler()
                                )
                        )
                        .logoutSuccessHandler(logoutSuccessHandler)
                )
                .build();
    }
}