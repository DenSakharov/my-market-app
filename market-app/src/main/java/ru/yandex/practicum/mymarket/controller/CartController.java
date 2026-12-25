package ru.yandex.practicum.mymarket.controller;

import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.dto.CartActionRequest;
import ru.yandex.practicum.mymarket.service.CartService;
import ru.yandex.practicum.mymarket.service.PaymentClientService;

import java.math.BigDecimal;

@Controller
public class CartController {

    private final CartService cartService;
    private final PaymentClientService paymentClientService;

    public CartController(
            CartService cartService,
            PaymentClientService paymentClientService) {
        this.cartService = cartService;
        this.paymentClientService = paymentClientService;
    }

    @GetMapping("/cart/items")
    public Mono<String> getCartItems(
            @RequestParam(name = "paymentError", required = false)
            String paymentError,
            Model model) {

        model.addAttribute("paymentError", paymentError);

        return cartService.getCart()
                .flatMap(cartDto -> {
                    model.addAttribute("items", cartDto.items());
                    model.addAttribute("total", cartDto.total());

                    return paymentClientService.getBalance()
                            .map(balance -> {
                                boolean sufficientFunds = balance.compareTo(
                                        BigDecimal.valueOf(cartDto.total())) >= 0;

                                model.addAttribute("balance", balance);
                                model.addAttribute("paymentAvailable", true);
                                model.addAttribute("sufficientFunds", sufficientFunds);

                                return "cart";
                            })
                            .switchIfEmpty(Mono.fromSupplier(() ->
                                    paymentUnavailable(model)))
                            .onErrorResume(error ->
                                    Mono.fromSupplier(() ->
                                            paymentUnavailable(model)));
                });
    }

    @PostMapping("/cart/items")
    public Mono<String> updateCartItems(
            @Valid @ModelAttribute CartActionRequest request,
            Model model) {

        return cartService.updateCart(request.getId(), request.getAction())
                .then(Mono.defer(() -> getCartItems(null, model)));
    }

    private String paymentUnavailable(Model model) {
        model.addAttribute("paymentAvailable", false);
        model.addAttribute("sufficientFunds", false);

        return "cart";
    }
}