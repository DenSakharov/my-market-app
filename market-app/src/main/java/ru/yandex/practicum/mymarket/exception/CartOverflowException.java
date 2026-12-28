package ru.yandex.practicum.mymarket.exception;

public class CartOverflowException extends RuntimeException {

    public CartOverflowException(Throwable cause) {
        super("Не удалось добавить товар: сумма корзины слишком большая",
                cause);
    }
}