package com.revuo.demo.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Order entity.
 *
 * BUG: Used directly as @RequestBody in controller — allows mass assignment.
 * Fields like 'status', 'totalAmount', and 'paidAt' can be set by the client.
 *
 * BUG: Contains business logic (calculateTotal, applyDiscount) that belongs
 * in a service layer, not a JPA entity.
 */
@Entity
@Table(name = "orders")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String customerEmail;

    private String customerName;

    @Column(nullable = false)
    private String status = "PENDING";

    @Column(precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Column(precision = 12, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    private String shippingAddress;

    private String paymentMethod;

    private String paymentTransactionId;

    private LocalDateTime paidAt;

    @Column(updatable = false)
    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    // BUG: userId stored as plain field — no foreign key, no verification
    private Long userId;

    @ElementCollection
    @CollectionTable(name = "order_items", joinColumns = @JoinColumn(name = "order_id"))
    private List<OrderItem> items = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    // ============================================================
    // BUG: Business logic in entity — should be in service layer
    // ============================================================

    /**
     * Calculates order total from items.
     * This logic belongs in OrderService, not in a JPA entity.
     */
    public BigDecimal calculateTotal() {
        BigDecimal total = BigDecimal.ZERO;
        for (OrderItem item : items) {
            BigDecimal lineTotal = item.getUnitPrice()
                    .multiply(BigDecimal.valueOf(item.getQuantity()));
            total = total.add(lineTotal);
        }
        this.totalAmount = total.subtract(discountAmount);
        return this.totalAmount;
    }

    /**
     * Applies a percentage discount.
     * Business logic in entity — violates single responsibility.
     */
    public void applyDiscount(double percentOff) {
        if (percentOff < 0 || percentOff > 100) {
            throw new IllegalArgumentException("Discount must be between 0 and 100");
        }
        BigDecimal total = calculateTotal();
        this.discountAmount = total.multiply(BigDecimal.valueOf(percentOff / 100.0));
        this.totalAmount = total.subtract(this.discountAmount);
    }

    /**
     * Marks order as paid. State management in entity is an anti-pattern.
     */
    public void markAsPaid(String transactionId) {
        this.status = "PAID";
        this.paymentTransactionId = transactionId;
        this.paidAt = LocalDateTime.now();
    }

    /**
     * Cancels the order. Again, should be in service with proper validation.
     */
    public void cancel() {
        if ("SHIPPED".equals(this.status)) {
            throw new IllegalStateException("Cannot cancel a shipped order");
        }
        this.status = "CANCELLED";
    }
}
