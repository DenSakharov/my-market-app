package ru.yandex.practicum.mymarket.service;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import ru.yandex.practicum.mymarket.model.User;
import ru.yandex.practicum.mymarket.repository.UserRepository;

import java.nio.charset.StandardCharsets;

@Service
public class RegistrationService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public RegistrationService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public Mono<User> register(String username, String password) {
        return Mono.defer(() -> {
            if (username == null ||
                    !username.matches("[a-zA-Z0-9_.-]{3,50}")) {
                return Mono.error(new IllegalArgumentException(
                        "Некорректное имя пользователя"));
            }

            if (password == null || password.length() < 8 ||
                    password.getBytes(StandardCharsets.UTF_8).length > 72) {
                return Mono.error(new IllegalArgumentException(
                        "Некорректная длина пароля"));
            }

            return Mono.fromCallable(() -> passwordEncoder.encode(password))
                    .subscribeOn(Schedulers.boundedElastic())
                    .map(hash -> new User(username, hash, true))
                    .flatMap(userRepository::save)
                    .onErrorMap(DuplicateKeyException.class,
                            ex -> new IllegalArgumentException(
                                    "Пользователь уже существует", ex));
        });
    }
}