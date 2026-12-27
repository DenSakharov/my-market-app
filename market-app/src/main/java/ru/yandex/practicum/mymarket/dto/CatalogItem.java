package ru.yandex.practicum.mymarket.dto;

public record CatalogItem(
        Long id,
        String title,
        String description,
        long price
) {}