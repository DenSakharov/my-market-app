package ru.yandex.practicum.mymarket.dto;

public record RegistrationRequest(
        String username,
        String password,
        String confirmPassword
) {
}