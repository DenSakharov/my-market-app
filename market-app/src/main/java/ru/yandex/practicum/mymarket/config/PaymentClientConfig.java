package ru.yandex.practicum.mymarket.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.AuthorizedClientServiceReactiveOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.ReactiveOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.ReactiveOAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.ReactiveOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.payment.api.PaymentApi;
import ru.yandex.practicum.mymarket.payment.client.ApiClient;

@Configuration
public class PaymentClientConfig {

    @Bean
    public ReactiveOAuth2AuthorizedClientManager paymentAuthorizedClientManager(
            ReactiveClientRegistrationRepository registrations,
            ReactiveOAuth2AuthorizedClientService authorizedClientService
    ) {
        var provider = ReactiveOAuth2AuthorizedClientProviderBuilder
                .builder()
                .clientCredentials()
                .build();

        var manager =
                new AuthorizedClientServiceReactiveOAuth2AuthorizedClientManager(
                        registrations,
                        authorizedClientService
                );

        manager.setAuthorizedClientProvider(provider);

        return manager;
    }

    @Bean
    public PaymentApi paymentApi(
            @Value("${payment.service.url}") String baseUrl,
            ReactiveOAuth2AuthorizedClientManager clientManager
    ) {
        WebClient webClient = WebClient.builder()
                .filter((request, next) -> {
                    var authorizeRequest = OAuth2AuthorizeRequest
                            .withClientRegistrationId("payment")
                            .principal("market-app")
                            .build();

                    return clientManager.authorize(authorizeRequest)
                            .switchIfEmpty(Mono.error(
                                    new IllegalStateException(
                                            "Payment OAuth2 authorization failed"
                                    )
                            ))
                            .flatMap(client -> {
                                ClientRequest authorizedRequest =
                                        ClientRequest.from(request)
                                                .headers(headers ->
                                                        headers.setBearerAuth(
                                                                client.getAccessToken()
                                                                        .getTokenValue()
                                                        )
                                                )
                                                .build();

                                return next.exchange(authorizedRequest);
                            });
                })
                .build();

        ApiClient apiClient = new ApiClient(webClient);
        apiClient.setBasePath(baseUrl);

        return new PaymentApi(apiClient);
    }
}