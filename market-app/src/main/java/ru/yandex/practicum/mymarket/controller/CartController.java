package ru.yandex.practicum.mymarket.controller;

import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.dto.CartActionRequest;
import ru.yandex.practicum.mymarket.model.OrderStatus;
import ru.yandex.practicum.mymarket.repository.OrderRepository;
import ru.yandex.practicum.mymarket.service.CartService;
import ru.yandex.practicum.mymarket.service.CurrentUserService;
import ru.yandex.practicum.mymarket.service.PaymentClientService;

import java.math.BigDecimal;

@Controller
public class CartController {

    private final CartService cartService;
    private final PaymentClientService paymentClientService;
    private final OrderRepository orderRepository;
    private final CurrentUserService currentUserService;

    public CartController(
            CartService cartService,
            PaymentClientService paymentClientService,
            OrderRepository orderRepository,
            CurrentUserService currentUserService
    ) {
        this.cartService = cartService;
        this.paymentClientService = paymentClientService;
        this.orderRepository = orderRepository;
        this.currentUserService = currentUserService;
    }

    @GetMapping("/cart/items")
    public Mono<String> getCartItems(
            @RequestParam(name = "paymentError", required = false)
            String paymentError,
            Model model
    ) {
        return currentUserService.requireUserId()
                .flatMap(userId ->
                        renderCart(userId, paymentError, model));
    }

    @PostMapping("/cart/items")
    public Mono<String> updateCartItems(
            @Valid @ModelAttribute CartActionRequest request,
            Model model
    ) {
        return currentUserService.requireUserId()
                .flatMap(userId ->
                        cartService.updateCart(
                                        userId,
                                        request.getId(),
                                        request.getAction())
                                .then(Mono.defer(() ->
                                        renderCart(userId, null, model))));
    }

    private Mono<String> renderCart(
            Long userId,
            String paymentError,
            Model model
    ) {
        model.addAttribute("paymentError", paymentError);

        return Mono.zip(
                        orderRepository.findFirstByUserIdAndStatus(
                                        userId,
                                        OrderStatus.PENDING)
                                .hasElement(),
                        orderRepository.findFirstByUserIdAndStatus(
                                        userId,
                                        OrderStatus.REVIEW_REQUIRED)
                                .hasElement()
                )
                .flatMap(statuses -> {
                    boolean pending = statuses.getT1();
                    boolean reviewRequired = statuses.getT2();

                    model.addAttribute("pendingPurchase", pending);
                    model.addAttribute("reviewRequired", reviewRequired);
                    model.addAttribute("cartLocked",
                            pending || reviewRequired);

                    return cartService.getCart(userId)
                            .flatMap(cartDto -> {
                                model.addAttribute("items", cartDto.items());
                                model.addAttribute("total", cartDto.total());

                                boolean validCart = cartDto.total() > 0
                                        && cartDto.items().stream()
                                        .allMatch(item ->
                                                item.price() > 0
                                                        && item.count() > 0);

                                model.addAttribute("validCart", validCart);

                                return paymentClientService.getBalance(userId)
                                        .map(balance -> {
                                            boolean sufficientFunds =
                                                    balance.compareTo(
                                                            BigDecimal.valueOf(
                                                                    cartDto.total()
                                                            )
                                                    ) >= 0;

                                            model.addAttribute("balance", balance);
                                            model.addAttribute("paymentAvailable", true);
                                            model.addAttribute("sufficientFunds",
                                                    sufficientFunds);

                                            return "cart";
                                        })
                                        .switchIfEmpty(Mono.fromSupplier(() ->
                                                paymentUnavailable(model)))
                                        .onErrorResume(error ->
                                                Mono.fromSupplier(() ->
                                                        paymentUnavailable(model)));
                            });
                });
    }

    private String paymentUnavailable(Model model) {
        model.addAttribute("paymentAvailable", false);
        model.addAttribute("sufficientFunds", false);

        return "cart";
    }
}