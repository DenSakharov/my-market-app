package ru.yandex.practicum.mymarket.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.config.SecurityConfig;
import ru.yandex.practicum.mymarket.dto.CartDto;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.model.Order;
import ru.yandex.practicum.mymarket.model.OrderStatus;
import ru.yandex.practicum.mymarket.repository.OrderRepository;
import ru.yandex.practicum.mymarket.repository.UserRepository;
import ru.yandex.practicum.mymarket.service.CartService;
import ru.yandex.practicum.mymarket.service.CurrentUserService;
import ru.yandex.practicum.mymarket.service.PaymentClientService;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.reactive.server
        .SecurityMockServerConfigurers.mockUser;

@WebFluxTest(CartController.class)
@Import(SecurityConfig.class)
class CartControllerTest {

    private static final Long USER_ID = 1L;
    private static final Long ITEM_ID = 1L;

    private static final Pattern BUY_FORM = Pattern.compile(
            "<form\\b[^>]*\\baction=\"/buy\"[^>]*>(.*?)</form>",
            Pattern.DOTALL
    );

    private static final Pattern BUTTON = Pattern.compile(
            "<button\\b([^>]*)>(.*?)</button>",
            Pattern.DOTALL
    );

    private static final Pattern DISABLED = Pattern.compile(
            "\\sdisabled(?:\\s*=|\\s|$)"
    );

    @Autowired
    private WebTestClient webTestClient;

    @MockitoBean
    private CartService cartService;

    @MockitoBean
    private PaymentClientService paymentClientService;

    @MockitoBean
    private OrderRepository orderRepository;

    @MockitoBean
    private CurrentUserService currentUserService;

    @MockitoBean
    private UserRepository userRepository;

    @BeforeEach
    void setUp() {
        when(currentUserService.requireUserId())
                .thenReturn(Mono.just(USER_ID));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cartScenarios")
    void cart_shouldRenderCorrectControls(Scenario scenario) {

        when(orderRepository.findFirstByUserIdAndStatus(
                USER_ID, OrderStatus.PENDING))
                .thenReturn(scenario.pending()
                        ? Mono.just(mock(Order.class))
                        : Mono.empty());

        when(orderRepository.findFirstByUserIdAndStatus(
                USER_ID, OrderStatus.REVIEW_REQUIRED))
                .thenReturn(scenario.reviewRequired()
                        ? Mono.just(mock(Order.class))
                        : Mono.empty());

        ItemDto item = mock(ItemDto.class);

        List<ItemDto> items;

        if (scenario.emptyCart()) {
            items = List.of();
        } else {
            when(item.id()).thenReturn(ITEM_ID);
            when(item.title()).thenReturn("Тестовый товар");
            when(item.description()).thenReturn("Описание");
            when(item.imgPath()).thenReturn("/items/1/image");
            when(item.price()).thenReturn(scenario.price());
            when(item.count()).thenReturn(scenario.count());

            items = List.of(item);
        }

        when(cartService.getCart(USER_ID))
                .thenReturn(Mono.just(
                        new CartDto(items, scenario.total())
                ));

        Mono<BigDecimal> balance = switch (scenario.paymentState()) {
            case AVAILABLE -> Mono.just(
                    BigDecimal.valueOf(scenario.balance()));

            case ERROR -> Mono.error(
                    new IllegalStateException(
                            "Payment service unavailable"));

            case EMPTY -> Mono.empty();
        };

        when(paymentClientService.getBalance(USER_ID))
                .thenReturn(balance);

        String html = webTestClient
                .mutateWith(mockUser("test-user").roles("USER"))
                .get()
                .uri("/cart/items")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertThat(html).isNotNull();

        var formMatcher = BUY_FORM.matcher(html);

        if (scenario.buyButtonPresent()) {
            assertThat(formMatcher.find())
                    .as("Форма покупки должна присутствовать")
                    .isTrue();

            var buttonMatcher = BUTTON.matcher(
                    formMatcher.group(1));

            assertThat(buttonMatcher.find()).isTrue();

            assertThat(isDisabled(buttonMatcher.group(1)))
                    .as("Состояние кнопки покупки")
                    .isEqualTo(scenario.buyButtonDisabled());

            assertThat(buttonMatcher.group(2))
                    .contains(scenario.buttonText());

        } else {
            assertThat(formMatcher.find())
                    .as("Форма покупки должна отсутствовать")
                    .isFalse();
        }

        verifyCartButtons(html, scenario);

        if (scenario.paymentState() != PaymentState.AVAILABLE) {
            assertThat(html)
                    .contains("Платёжный сервис недоступен");
        } else {
            assertThat(html)
                    .doesNotContain("Платёжный сервис недоступен");
        }

        if (scenario.reviewRequired()) {
            assertThat(html)
                    .contains("Обнаружен конфликт платёжных данных")
                    .doesNotContain("Обнаружена незавершённая покупка");

        } else if (scenario.pending()) {
            assertThat(html)
                    .contains("Обнаружена незавершённая покупка");
        }

        verify(cartService).getCart(USER_ID);
        verify(paymentClientService).getBalance(USER_ID);

        verify(cartService, never())
                .updateCart(anyLong(), anyLong(), any());
    }

    private void verifyCartButtons(
            String html,
            Scenario scenario) {

        var matcher = BUTTON.matcher(html);

        int cartButtons = 0;

        while (matcher.find()) {
            String attributes = matcher.group(1);

            if (!attributes.contains("name=\"action\"")) {
                continue;
            }

            cartButtons++;

            assertThat(isDisabled(attributes))
                    .as("Кнопка изменения корзины: %s", attributes)
                    .isEqualTo(
                            scenario.pending()
                                    || scenario.reviewRequired());
        }

        assertThat(cartButtons)
                .isEqualTo(scenario.emptyCart() ? 0 : 3);
    }

    private boolean isDisabled(String attributes) {
        return DISABLED.matcher(attributes).find();
    }

    private static Stream<Scenario> cartScenarios() {
        return Stream.of(
                new Scenario(
                        "Достаточный баланс",
                        false, false, false,
                        100, 2, 200,
                        PaymentState.AVAILABLE, 1000,
                        true, false, "Купить"),

                new Scenario(
                        "Баланс равен стоимости",
                        false, false, false,
                        100, 2, 200,
                        PaymentState.AVAILABLE, 200,
                        true, false, "Купить"),

                new Scenario(
                        "Недостаточный баланс",
                        false, false, false,
                        100, 2, 200,
                        PaymentState.AVAILABLE, 199,
                        true, true, "Купить"),

                new Scenario(
                        "Платёжный сервис возвращает ошибку",
                        false, false, false,
                        100, 2, 200,
                        PaymentState.ERROR, 0,
                        true, true, "Купить"),

                new Scenario(
                        "Платёжный сервис возвращает пустой ответ",
                        false, false, false,
                        100, 2, 200,
                        PaymentState.EMPTY, 0,
                        true, true, "Купить"),

                new Scenario(
                        "Пустая корзина",
                        false, false, true,
                        0, 0, 0,
                        PaymentState.AVAILABLE, 1000,
                        false, false, ""),

                new Scenario(
                        "Некорректная цена",
                        false, false, false,
                        -100, 2, -200,
                        PaymentState.AVAILABLE, 1000,
                        true, true, "Купить"),

                new Scenario(
                        "Некорректное количество",
                        false, false, false,
                        100, 0, 0,
                        PaymentState.AVAILABLE, 1000,
                        true, true, "Купить"),

                new Scenario(
                        "PENDING: достаточный баланс",
                        true, false, false,
                        100, 2, 200,
                        PaymentState.AVAILABLE, 1000,
                        true, false, "Завершить покупку"),

                new Scenario(
                        "PENDING: недостаточный баланс",
                        true, false, false,
                        100, 2, 200,
                        PaymentState.AVAILABLE, 0,
                        true, false, "Завершить покупку"),

                new Scenario(
                        "PENDING: оплата недоступна",
                        true, false, false,
                        100, 2, 200,
                        PaymentState.ERROR, 0,
                        true, true, "Завершить покупку"),

                new Scenario(
                        "PENDING: пустой ответ оплаты",
                        true, false, false,
                        100, 2, 200,
                        PaymentState.EMPTY, 0,
                        true, true, "Завершить покупку"),

                new Scenario(
                        "REVIEW_REQUIRED: оплата доступна",
                        false, true, false,
                        100, 2, 200,
                        PaymentState.AVAILABLE, 1000,
                        true, true, "Покупка требует проверки"),

                new Scenario(
                        "REVIEW_REQUIRED: оплата недоступна",
                        false, true, false,
                        100, 2, 200,
                        PaymentState.ERROR, 0,
                        true, true, "Покупка требует проверки"),

                new Scenario(
                        "REVIEW_REQUIRED имеет приоритет над PENDING",
                        true, true, false,
                        100, 2, 200,
                        PaymentState.AVAILABLE, 1000,
                        true, true, "Покупка требует проверки")
        );
    }

    private enum PaymentState {
        AVAILABLE,
        ERROR,
        EMPTY
    }

    private record Scenario(
            String name,
            boolean pending,
            boolean reviewRequired,
            boolean emptyCart,
            long price,
            int count,
            long total,
            PaymentState paymentState,
            long balance,
            boolean buyButtonPresent,
            boolean buyButtonDisabled,
            String buttonText
    ) {
        @Override
        public String toString() {
            return name;
        }
    }
}