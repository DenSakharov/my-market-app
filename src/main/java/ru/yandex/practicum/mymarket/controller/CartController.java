package ru.yandex.practicum.mymarket.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.model.CartAction;
import ru.yandex.practicum.mymarket.service.CartService;
import org.springframework.ui.Model;

@Controller
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping("/cart/items")
    public Mono<String> getCartItems(Model model) {
        return cartService.getCart()
                .map(cartDto -> {
                    model.addAttribute("items", cartDto.items());
                    model.addAttribute("total", cartDto.total());

                    return "cart";
                });
    }

    @PostMapping("/cart/items")
    public Mono<String> updateCartItems(
            @RequestParam("id") Long id,
            @RequestParam("action") CartAction action,
            Model model) {

        return cartService.updateCart(id, action)
                .then(getCartItems(model));
    }
}
