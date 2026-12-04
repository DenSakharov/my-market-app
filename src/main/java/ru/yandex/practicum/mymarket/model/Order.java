package ru.yandex.practicum.mymarket.model;

import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.List;

@Entity(name = "PurchaseOrder")
@Table(name = "orders")
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToMany(
            mappedBy = "order",
            cascade = CascadeType.ALL,
            fetch = FetchType.LAZY
    )
    private List<OrderItem> items = new ArrayList<>();

    @Column(name = "total_sum", nullable = false)
    private long totalSum;

    public Order() {
    }

    public void addItem(Item item, int count) {
        var orderItem = new OrderItem(this, item, count);
        items.add(orderItem);
        totalSum += orderItem.getPrice() * orderItem.getCount();
    }

    public Long getId() {
        return id;
    }

    public List<OrderItem> getItems() {
        return List.copyOf(items);
    }

    public long getTotalSum() {
        return totalSum;
    }
}