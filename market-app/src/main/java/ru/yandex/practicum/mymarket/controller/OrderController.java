package ru.yandex.practicum.mymarket.controller;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.service.CurrentUserService;
import ru.yandex.practicum.mymarket.service.OrderService;

@Controller
public class OrderController {

    private final OrderService orderService;
    private final CurrentUserService currentUserService;

    public OrderController(
            OrderService orderService,
            CurrentUserService currentUserService
    ) {
        this.orderService = orderService;
        this.currentUserService = currentUserService;
    }

    @GetMapping("/orders")
    public Mono<String> getOrders(Model model) {
        return currentUserService.requireUserId()
                .flatMapMany(orderService::findAll)
                .collectList()
                .map(orderDtos -> {
                    model.addAttribute("orders", orderDtos);

                    return "orders";
                });
    }

    @GetMapping("/orders/{id}")
    public Mono<String> getOrder(
            @PathVariable("id") Long id,
            @RequestParam(defaultValue = "false") boolean newOrder,
            Model model
    ) {
        return currentUserService.requireUserId()
                .flatMap(userId ->
                        orderService.findById(userId, id))
                .map(orderDto -> {
                    model.addAttribute("order", orderDto);
                    model.addAttribute("newOrder", newOrder);

                    return "order";
                });
    }

    @PostMapping("/buy")
    public Mono<String> buyOrder() {
        return currentUserService.requireUserId()
                .flatMap(orderService::buy)
                .map(orderId ->
                        "redirect:/orders/" + orderId + "?newOrder=true")
                .onErrorResume(ResponseStatusException.class, error -> {
                    if (error.getStatusCode()
                            == HttpStatus.UNPROCESSABLE_ENTITY) {
                        return Mono.just(
                                "redirect:/cart/items?paymentError=reviewRequired");
                    }

                    if (error.getStatusCode() == HttpStatus.CONFLICT) {
                        return Mono.just(
                                "redirect:/cart/items?paymentError=insufficient");
                    }

                    if (error.getStatusCode() == HttpStatus.SERVICE_UNAVAILABLE
                            || error.getStatusCode() == HttpStatus.BAD_GATEWAY) {
                        return Mono.just(
                                "redirect:/cart/items?paymentError=unavailable");
                    }

                    return Mono.error(error);
                });
    }
}