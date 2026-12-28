package ru.yandex.practicum.mymarket.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.dto.RegistrationRequest;
import ru.yandex.practicum.mymarket.service.RegistrationService;

@Controller
public class RegistrationController {

    private final RegistrationService registrationService;

    public RegistrationController(
            RegistrationService registrationService) {
        this.registrationService = registrationService;
    }

    @GetMapping("/register")
    public String registrationPage() {
        return "register";
    }

    @PostMapping("/register")
    public Mono<String> register(
            @ModelAttribute RegistrationRequest request,
            Model model) {

        if (request.password() == null ||
                !request.password().equals(request.confirmPassword())) {

            model.addAttribute("error", "Пароли не совпадают");
            model.addAttribute("username", request.username());

            return Mono.just("register");
        }

        return registrationService.register(
                        request.username(),
                        request.password())
                .thenReturn("redirect:/login?registered")
                .onErrorResume(IllegalArgumentException.class, ex -> {
                    model.addAttribute("error", ex.getMessage());
                    model.addAttribute("username", request.username());

                    return Mono.just("register");
                });
    }
}