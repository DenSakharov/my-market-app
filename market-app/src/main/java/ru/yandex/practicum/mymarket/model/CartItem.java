package ru.yandex.practicum.mymarket.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("cart_items")
public class CartItem {

    @Id
    private Long id;

    private Long itemId;

    private int count;

    protected CartItem() {
    }

    public CartItem(Long itemId) {
        this.itemId = itemId;
        this.count = 1;
    }

    public Long getId() {
        return id;
    }

    public Long getItemId() {
        return itemId;
    }

    public int getCount() {
        return count;
    }

    public void increment() {
        count++;
    }

    public void decrement() {
        if (count > 1) {
            count--;
        }
    }
}