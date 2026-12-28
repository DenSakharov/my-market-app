package ru.yandex.practicum.mymarket.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ru.yandex.practicum.mymarket.payment.api.PaymentApi;
import ru.yandex.practicum.mymarket.payment.client.ApiClient;

@Configuration
public class PaymentClientConfig {

    @Bean
    public PaymentApi paymentApi(
            @Value("${payment.service.url}") String baseUrl
    ) {
        ApiClient apiClient = new ApiClient();
        apiClient.setBasePath(baseUrl);

        return new PaymentApi(apiClient);
    }
}