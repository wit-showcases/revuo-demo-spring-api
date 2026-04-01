package com.revuo.demo.service;

import com.revuo.demo.model.Order;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/**
 * Service for processing payments via external payment API.
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    // BUG: HARDCODED API KEY — secret committed to source code
    // Should be in application.properties or Vault/environment variable
    private static final String API_KEY = "payment_key_abc123def456ghi789jkl012mno345";

    // BUG: HTTP instead of HTTPS — payment data sent in plaintext
    private static final String PAYMENT_API_URL = "http://payment-api.example.com/v1/charges";

    /**
     * Process a payment for the given order.
     *
     * BUG: Creates a new RestTemplate per request — no connection pooling.
     * BUG: No timeout configured — can block indefinitely.
     * BUG: Swallows exceptions silently.
     */
    public boolean processPayment(Order order) {
        log.info("Processing payment for order {}, amount: {}", order.getId(), order.getTotalAmount());

        try {
            // BUG: new RestTemplate per call — should be a shared, configured bean
            RestTemplate restTemplate = new RestTemplate();

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("Authorization", "Bearer " + API_KEY);

            Map<String, Object> payload = new HashMap<>();
            payload.put("amount", order.getTotalAmount());
            payload.put("currency", "usd");
            payload.put("customer_email", order.getCustomerEmail());
            payload.put("order_id", order.getId());
            payload.put("description", "Order #" + order.getId());

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(payload, headers);

            // BUG: synchronous call with no timeout — blocks request thread
            String response = restTemplate.postForObject(PAYMENT_API_URL, request, String.class);

            log.info("Payment response: {}", response);
            return true;

        } catch (Exception e) {
            // BUG: catches generic Exception, swallows it with only a log
            // No retry logic, no dead letter queue, no user notification
            log.error("Payment failed for order {}", order.getId());
            /* TODO: handle this properly */
            return false;
        }
    }

    /**
     * Refund a payment.
     *
     * BUG: Same issues — hardcoded key, HTTP, new RestTemplate, generic catch.
     */
    public boolean refundPayment(String transactionId, BigDecimal amount) {
        try {
            RestTemplate restTemplate = new RestTemplate();

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("Authorization", "Bearer " + API_KEY);

            Map<String, Object> payload = new HashMap<>();
            payload.put("transaction_id", transactionId);
            payload.put("amount", amount);

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(payload, headers);

            // BUG: HTTP endpoint for refunds too
            String refundUrl = "http://payment-api.example.com/v1/refunds";
            restTemplate.postForObject(refundUrl, request, String.class);

            return true;
        } catch (Exception e) {
            log.error("Refund failed for transaction {}", transactionId);
            return false;
        }
    }
}
