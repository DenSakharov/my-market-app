package ru.yandex.practicum.mymarket.controller;

import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.dto.CartActionRequest;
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
            @Valid @ModelAttribute CartActionRequest request,
            Model model) {

        return cartService.updateCart(request.getId(), request.getAction())
                .then(getCartItems(model));
    }
}
