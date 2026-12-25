package ru.yandex.practicum.mymarket.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("order_items")
public class OrderItem {

    @Id
    private Long id;

    private Long orderId;

    private Long itemId;

    private String title;

    private long price;

    private int count;

    protected OrderItem() {
    }

    public OrderItem(Long orderId, Item item, int count) {
        if (count <= 0) {
            throw new IllegalArgumentException(
                    "Количество должно быть положительным"
            );
        }

        this.orderId = orderId;
        this.itemId = item.getId();
        this.title = item.getTitle();
        this.price = item.getPrice();
        this.count = count;
    }

    public Long getId() {
        return id;
    }

    public Long getOrderId() {
        return orderId;
    }

    public Long getItemId() {
        return itemId;
    }

    public String getTitle() {
        return title;
    }

    public long getPrice() {
        return price;
    }

    public int getCount() {
        return count;
    }
}