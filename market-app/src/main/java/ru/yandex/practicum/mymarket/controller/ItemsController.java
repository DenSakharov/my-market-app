package ru.yandex.practicum.mymarket.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.dto.CartActionRequest;
import ru.yandex.practicum.mymarket.dto.ItemActionRequest;
import ru.yandex.practicum.mymarket.dto.PagingDto;
import ru.yandex.practicum.mymarket.model.ItemSort;
import ru.yandex.practicum.mymarket.service.CartService;
import ru.yandex.practicum.mymarket.service.CurrentUserService;
import ru.yandex.practicum.mymarket.service.ItemService;

import java.util.Optional;

@Controller
public class ItemsController {

    private final ItemService itemService;
    private final CartService cartService;
    private final CurrentUserService currentUserService;

    public ItemsController(
            ItemService itemService,
            CartService cartService,
            CurrentUserService currentUserService
    ) {
        this.itemService = itemService;
        this.cartService = cartService;
        this.currentUserService = currentUserService;
    }

    @GetMapping({"/", "/items"})
    public Mono<String> getItems(
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "NO") ItemSort sort,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "5") int pageSize,
            Model model
    ) {
        if (pageNumber < 1 || pageSize < 1 || pageSize > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Некорректные параметры пагинации"
            );
        }

        return currentUserService.findUserId()
                .map(Optional::of)
                .defaultIfEmpty(Optional.empty())
                .flatMap(userId -> {
                    model.addAttribute(
                            "authenticated",
                            userId.isPresent());

                    return itemService.findItems(
                            search,
                            sort,
                            pageNumber,
                            pageSize,
                            userId
                    );
                })
                .map(page -> {
                    model.addAttribute("items", page.getContent());
                    model.addAttribute("search", search);
                    model.addAttribute("sort", sort.name());
                    model.addAttribute("paging", new PagingDto(
                            pageSize,
                            pageNumber,
                            page.hasPrevious(),
                            page.hasNext()
                    ));

                    return "items";
                });
    }

    @GetMapping("/items/{id}/image")
    @ResponseBody
    public Mono<ResponseEntity<byte[]>> getItemImage(
            @PathVariable Long id
    ) {
        return itemService.findById(id).map(item -> {
            if (item.getImage() == null
                    || item.getImage().length == 0) {
                return ResponseEntity.notFound().build();
            }

            var contentType = item.getImageContentType() == null
                    ? MediaType.APPLICATION_OCTET_STREAM
                    : MediaType.parseMediaType(
                    item.getImageContentType());

            return ResponseEntity.ok()
                    .contentType(contentType)
                    .header("X-Content-Type-Options", "nosniff")
                    .body(item.getImage());
        });
    }

    @GetMapping("/items/{id}")
    public Mono<String> getItemPage(
            @PathVariable("id") Long id,
            Model model
    ) {
        return currentUserService.findUserId()
                .map(Optional::of)
                .defaultIfEmpty(Optional.empty())
                .flatMap(userId ->
                        renderItemPage(id, userId, model));
    }

    @PostMapping("/items/{id}")
    public Mono<String> updateItemCart(
            @PathVariable("id") Long id,
            @Valid @ModelAttribute ItemActionRequest request,
            Model model
    ) {
        return currentUserService.requireUserId()
                .flatMap(userId ->
                        cartService.updateCart(
                                        userId,
                                        id,
                                        request.action())
                                .then(Mono.defer(() ->
                                        renderItemPage(
                                                id,
                                                Optional.of(userId),
                                                model))));
    }

    @PostMapping("/items")
    public Mono<String> postItems(
            @Valid @ModelAttribute CartActionRequest request
    ) {
        String redirectUrl = UriComponentsBuilder
                .fromPath("/items")
                .queryParam("search", "{search}")
                .queryParam("sort", request.getSort().name())
                .queryParam("pageNumber", request.getPageNumber())
                .queryParam("pageSize", request.getPageSize())
                .encode()
                .buildAndExpand(request.getSearch())
                .toUriString();

        return currentUserService.requireUserId()
                .flatMap(userId ->
                        cartService.updateCart(
                                userId,
                                request.getId(),
                                request.getAction()))
                .thenReturn("redirect:" + redirectUrl);
    }

    private Mono<String> renderItemPage(
            Long id,
            Optional<Long> userId,
            Model model
    ) {
        model.addAttribute("authenticated", userId.isPresent());

        return itemService.findItemDtoById(id, userId)
                .map(itemDto -> {
                    model.addAttribute("item", itemDto);
                    return "item";
                });
    }
}