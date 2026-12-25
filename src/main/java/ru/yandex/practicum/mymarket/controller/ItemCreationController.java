package ru.yandex.practicum.mymarket.controller;

import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.dto.CreateItemRequest;
import ru.yandex.practicum.mymarket.service.ItemService;

@Controller
public class ItemCreationController {
    private static final String FORM_VIEW = "item-create";
    private static final String FORM_ATTRIBUTE = "createItemRequest";

    private final ItemService itemService;

    public ItemCreationController(ItemService itemService) {
        this.itemService = itemService;
    }

    @GetMapping("/items/new")
    public String showCreateForm(Model model) {
        model.addAttribute(FORM_ATTRIBUTE, new CreateItemRequest());
        return FORM_VIEW;
    }

    @PostMapping("/items/new")
    public Mono<String> createItem(
            @Valid @ModelAttribute(FORM_ATTRIBUTE) CreateItemRequest request,
            BindingResult bindingResult
    ) {
        if (request.getImage() == null) {
            bindingResult.rejectValue("image", "required", "Выберите изображение");
        }

        if (bindingResult.hasErrors()) {
            return Mono.just(FORM_VIEW);
        }

        return itemService.createItem(request)
                .thenReturn("redirect:/items")
                .onErrorResume(IllegalArgumentException.class, e -> {
                    bindingResult.rejectValue("image", "invalid", e.getMessage());
                    return Mono.just(FORM_VIEW);
        });
    }
}