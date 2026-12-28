package ru.yandex.practicum.mymarket.dto;

import jakarta.validation.constraints.NotNull;
import ru.yandex.practicum.mymarket.model.CartAction;

public record ItemActionRequest(
        @NotNull CartAction action
) {
}