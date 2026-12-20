package ru.yandex.practicum.mymarket.model;

import jakarta.persistence.*;

@Entity
@Table(name = "order_items")
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false)
    private Item item;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private long price;

    @Column(nullable = false)
    private int count;

    protected OrderItem() {
    }

    public OrderItem(Order order, Item item, int count) {
        if (count <= 0) {
            throw new IllegalArgumentException(
                    "Количество должно быть положительным"
            );
        }

        this.order = order;
        this.item = item;
        this.title = item.getTitle();
        this.price = item.getPrice();
        this.count = count;
    }

    public Long getId() {
        return id;
    }

    public Order getOrder() {
        return order;
    }

    public Item getItem() {
        return item;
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