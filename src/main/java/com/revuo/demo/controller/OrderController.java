package com.revuo.demo.controller;

import com.revuo.demo.model.Order;
import com.revuo.demo.repository.OrderRepository;
import com.revuo.demo.service.PaymentService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Order management controller.
 *
 * BUG: No authentication or authorization on any endpoint.
 * BUG: IDOR vulnerability — any user can access any order by ID.
 */
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private static final Logger log = LoggerFactory.getLogger(OrderController.class);

    private final OrderRepository orderRepository;
    private final PaymentService paymentService;

    /**
     * List all orders.
     *
     * BUG: No auth check — returns ALL orders for ALL users.
     * Should filter by authenticated user.
     */
    @GetMapping
    public ResponseEntity<List<Order>> getAllOrders() {
        return ResponseEntity.ok(orderRepository.findAll());
    }

    /**
     * Get order by ID.
     *
     * BUG: IDOR — no ownership check. Any user can view any order by guessing the ID.
     * Should verify that the authenticated user owns this order.
     */
    @GetMapping("/{id}")
    public ResponseEntity<Order> getOrderById(@PathVariable Long id) {
        return orderRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Create a new order.
     *
     * BUG: Mass assignment — accepts full Order entity as request body.
     * Client can set 'status', 'totalAmount', 'paidAt', 'paymentTransactionId'
     * directly, bypassing business logic.
     *
     * BUG: Synchronous payment call in request thread — no timeout.
     */
    @PostMapping
    public ResponseEntity<Map<String, Object>> createOrder(@RequestBody Order order) {
        log.info("Creating order for customer: {}", order.getCustomerEmail());

        // Calculate total from items
        order.calculateTotal();
        order.setStatus("PENDING");

        // Save order first
        Order saved = orderRepository.save(order);

        // BUG: Synchronous payment call — blocks HTTP thread
        // Should be async (message queue, @Async, CompletableFuture)
        boolean paymentSuccess = paymentService.processPayment(saved);

        Map<String, Object> response = new HashMap<>();

        if (paymentSuccess) {
            saved.markAsPaid("txn_" + System.currentTimeMillis());
            orderRepository.save(saved);
            response.put("status", "success");
            response.put("order", saved);
        } else {
            saved.setStatus("PAYMENT_FAILED");
            orderRepository.save(saved);
            response.put("status", "payment_failed");
            response.put("order", saved);
        }

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Cancel an order.
     *
     * BUG: No ownership verification — any user can cancel any order.
     * BUG: Catches generic Exception.
     */
    @PostMapping("/{id}/cancel")
    public ResponseEntity<Object> cancelOrder(@PathVariable Long id) {
        try {
            Order order = orderRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Order not found"));

            order.cancel();
            orderRepository.save(order);

            // Attempt refund if payment was made
            if (order.getPaymentTransactionId() != null) {
                paymentService.refundPayment(order.getPaymentTransactionId(), order.getTotalAmount());
            }

            return ResponseEntity.ok(order);
        } catch (Exception e) {
            // BUG: catches generic Exception, returns bare string
            return ResponseEntity.badRequest().body("error: " + e.getMessage());
        }
    }

    /**
     * Get orders by status.
     *
     * BUG: No auth — exposes all orders filtered by status.
     */
    @GetMapping("/status/{status}")
    public ResponseEntity<List<Order>> getOrdersByStatus(@PathVariable String status) {
        return ResponseEntity.ok(orderRepository.findByStatus(status));
    }

    /**
     * Get orders by customer email.
     *
     * BUG: No auth — anyone can look up orders by email.
     * Information disclosure vulnerability.
     */
    @GetMapping("/customer")
    public ResponseEntity<List<Order>> getOrdersByCustomer(@RequestParam String email) {
        return ResponseEntity.ok(orderRepository.findByCustomerEmail(email));
    }
}
