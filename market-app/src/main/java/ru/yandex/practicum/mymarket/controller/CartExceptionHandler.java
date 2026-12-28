package ru.yandex.practicum.mymarket.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import ru.yandex.practicum.mymarket.exception.CartOverflowException;

@ControllerAdvice(annotations = Controller.class)
public class CartExceptionHandler {

    @ExceptionHandler(CartOverflowException.class)
    public String handleCartOverflow(CartOverflowException exception) {
        return "redirect:/cart/items?paymentError=cartOverflow";
    }
}