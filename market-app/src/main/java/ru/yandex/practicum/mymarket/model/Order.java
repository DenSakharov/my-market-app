package ru.yandex.practicum.mymarket.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import java.util.UUID;

@Table("orders")
public class Order {

    @Id
    private Long id;

    private long totalSum;

    private UUID purchaseId;

    private OrderStatus status;

    protected Order() {
    }

    public Order(long totalSum) {
        this.totalSum = totalSum;
        this.purchaseId = UUID.randomUUID();
        this.status = OrderStatus.PENDING;
    }

    public Long getId() {
        return id;
    }

    public long getTotalSum() {
        return totalSum;
    }

    public UUID getPurchaseId() {
        return purchaseId;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public void complete() {
        this.status = OrderStatus.COMPLETED;
    }

    public void requireReview() {
        this.status = OrderStatus.REVIEW_REQUIRED;
    }

    public void fail() {
        this.status = OrderStatus.FAILED;
    }
}