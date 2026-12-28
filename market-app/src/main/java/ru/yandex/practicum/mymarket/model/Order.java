package ru.yandex.practicum.mymarket.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import java.util.UUID;

@Table("orders")
public class Order {

    @Id
    private Long id;

    private Long userId;

    private long totalSum;

    private UUID purchaseId;

    private OrderStatus status;

    protected Order() {
    }

    public Order(Long userId, long totalSum) {
        this.userId = userId;
        this.totalSum = totalSum;
        this.purchaseId = UUID.randomUUID();
        this.status = OrderStatus.PENDING;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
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