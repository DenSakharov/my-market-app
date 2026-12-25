package ru.yandex.practicum.mymarket.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("orders")
public class Order {

    @Id
    private Long id;

    private long totalSum;

    protected Order() {
    }

    public Order(long totalSum) {
        this.totalSum = totalSum;
    }

    public Long getId() {
        return id;
    }

    public long getTotalSum() {
        return totalSum;
    }
}