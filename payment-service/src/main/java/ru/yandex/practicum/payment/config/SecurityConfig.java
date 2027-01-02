package ru.yandex.practicum.payment.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;

import java.time.Duration;
import java.util.List;
import java.util.Map;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(
            ServerHttpSecurity http
    ) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .securityContextRepository(
                        NoOpServerSecurityContextRepository.getInstance()
                )
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers("/api/**").authenticated()
                        .anyExchange().denyAll()
                )
                .oauth2ResourceServer(oauth2 ->
                        oauth2.jwt(Customizer.withDefaults())
                )
                .build();
    }

    @Bean
    public ReactiveJwtDecoder jwtDecoder(
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}")
            String issuerUri,

            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}")
            String jwkSetUri,

            @Value("${payment.security.max-token-lifetime}")
            Duration maxTokenLifetime
    ) {
        var decoder = NimbusReactiveJwtDecoder
                .withJwkSetUri(jwkSetUri)
                .build();

        var defaultClaimConverter =
                MappedJwtClaimSetConverter.withDefaults(Map.of());

        decoder.setClaimSetConverter(claims -> {
            var convertedClaims = defaultClaimConverter.convert(claims);

            if (!claims.containsKey("iat")) {
                convertedClaims.remove("iat");
            }

            return convertedClaims;
        });

        var issuerValidator =
                JwtValidators.createDefaultWithIssuer(issuerUri);

        var audienceValidator = new JwtClaimValidator<List<String>>(
                "aud",
                audience -> audience != null
                        && audience.contains("payment-service")
        );

        var clientValidator = new JwtClaimValidator<String>(
                "azp",
                "market-app"::equals
        );

        var lifetimeValidator = tokenLifetimeValidator(maxTokenLifetime);

        decoder.setJwtValidator(
                new DelegatingOAuth2TokenValidator<Jwt>(
                        issuerValidator,
                        audienceValidator,
                        clientValidator,
                        lifetimeValidator
                )
        );

        return decoder;
    }

    private OAuth2TokenValidator<Jwt> tokenLifetimeValidator(
            Duration maxTokenLifetime
    ) {
        if (maxTokenLifetime.isZero() || maxTokenLifetime.isNegative()) {
            throw new IllegalArgumentException(
                    "Maximum token lifetime must be positive"
            );
        }

        return jwt -> {
            var issuedAt = jwt.getIssuedAt();
            var expiresAt = jwt.getExpiresAt();

            if (issuedAt == null || expiresAt == null) {
                return invalidToken("Token must contain iat and exp claims");
            }

            if (!expiresAt.isAfter(issuedAt)) {
                return invalidToken("Token expiration must be after issuance");
            }

            var lifetime = Duration.between(issuedAt, expiresAt);

            if (lifetime.compareTo(maxTokenLifetime) > 0) {
                return invalidToken("Token lifetime exceeds the allowed maximum");
            }

            return OAuth2TokenValidatorResult.success();
        };
    }

    private OAuth2TokenValidatorResult invalidToken(String description) {
        return OAuth2TokenValidatorResult.failure(
                new OAuth2Error("invalid_token", description, null)
        );
    }
}