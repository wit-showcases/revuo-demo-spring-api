package com.revuo.demo.controller;

import com.revuo.demo.dto.ProductRequest;
import com.revuo.demo.model.Category;
import com.revuo.demo.model.Product;
import com.revuo.demo.repository.CategoryRepository;
import com.revuo.demo.repository.ProductRepository;
import com.revuo.demo.service.ProductService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Product management controller.
 *
 * Handles CRUD operations, search, bulk operations, and notifications.
 */
@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
public class ProductController {

    private static final Logger log = LoggerFactory.getLogger(ProductController.class);

    private final ProductService productService;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;

    @PersistenceContext
    private EntityManager entityManager;

    // ============================================================
    // Basic CRUD
    // ============================================================

    @GetMapping
    public ResponseEntity<List<Product>> getAllProducts() {
        List<Product> products = productService.getAllProducts();

        // BUG: N+1 query — accessing lazy-loaded category in a loop
        // Each call to getCategoryName() triggers a separate SQL query
        for (Product product : products) {
            if (product.getCategory() != null) {
                log.info("Product {} belongs to category: {}",
                        product.getName(), product.getCategory().getName());
            }
        }

        return ResponseEntity.ok(products);
    }

    @GetMapping("/{id}")
    public ResponseEntity<Product> getProductById(@PathVariable Long id) {
        Optional<Product> product = productService.getProductById(id);
        if (product.isPresent()) {
            return ResponseEntity.ok(product.get());
        }
        // BUG: inconsistent error handling — returns null body instead of proper error
        return null;
    }

    @PostMapping
    public ResponseEntity<Product> createProduct(@RequestBody ProductRequest request) {
        // BUG: all business logic, validation, and side effects in controller

        // Manual validation (should use @Valid + annotations on DTO)
        if (request.getName() == null || request.getName().trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Product name is required");
        }
        if (request.getPrice() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Product price is required");
        }
        if (request.getPrice().compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Price cannot be negative");
        }
        if (request.getStockQuantity() != null && request.getStockQuantity() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Stock quantity cannot be negative");
        }

        // Build entity manually
        Product product = new Product();
        product.setName(request.getName().trim());
        product.setDescription(request.getDescription());
        product.setPrice(request.getPrice());
        product.setStockQuantity(request.getStockQuantity() != null ? request.getStockQuantity() : 0);
        product.setSku(request.getSku());
        product.setImageUrl(request.getImageUrl());
        product.setActive(request.getActive() != null ? request.getActive() : true);

        // Category lookup
        if (request.getCategoryId() != null) {
            Category category = categoryRepository.findById(request.getCategoryId())
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST, "Category not found"));
            product.setCategory(category);
        }

        Product saved = productService.createProduct(product);

        // Inline audit logging (should be in a separate service or aspect)
        log.info("AUDIT: Product created - id={}, name={}, price={}, createdBy=system, timestamp={}",
                saved.getId(), saved.getName(), saved.getPrice(), LocalDateTime.now());

        // Inline email notification logic (should be async, in a separate service)
        sendProductNotification(saved, "CREATED");

        // Inline analytics tracking (should be event-driven)
        trackProductEvent(saved.getId(), "product_created", Map.of(
                "name", saved.getName(),
                "price", saved.getPrice().toString(),
                "category", saved.getCategory() != null ? saved.getCategory().getName() : "none"
        ));

        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Product> updateProduct(@PathVariable Long id,
                                                  @RequestBody ProductRequest request) {
        Product existing = productService.getProductById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));

        if (request.getName() != null) {
            existing.setName(request.getName().trim());
        }
        if (request.getDescription() != null) {
            existing.setDescription(request.getDescription());
        }
        if (request.getPrice() != null) {
            if (request.getPrice().compareTo(BigDecimal.ZERO) < 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Price cannot be negative");
            }
            existing.setPrice(request.getPrice());
        }
        if (request.getStockQuantity() != null) {
            existing.setStockQuantity(request.getStockQuantity());
        }
        if (request.getSku() != null) {
            existing.setSku(request.getSku());
        }
        if (request.getImageUrl() != null) {
            existing.setImageUrl(request.getImageUrl());
        }
        if (request.getActive() != null) {
            existing.setActive(request.getActive());
        }
        if (request.getCategoryId() != null) {
            Category category = categoryRepository.findById(request.getCategoryId())
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST, "Category not found"));
            existing.setCategory(category);
        }

        Product updated = productService.updateProduct(existing);

        log.info("AUDIT: Product updated - id={}, timestamp={}", id, LocalDateTime.now());
        sendProductNotification(updated, "UPDATED");

        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteProduct(@PathVariable Long id) {
        productService.getProductById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));

        productService.deleteProduct(id);
        log.info("AUDIT: Product deleted - id={}, timestamp={}", id, LocalDateTime.now());

        return ResponseEntity.noContent().build();
    }

    // ============================================================
    // Search — SQL injection vulnerability
    // ============================================================

    /**
     * Search products by name using native query.
     *
     * BUG: SQL INJECTION — user input concatenated directly into SQL string.
     * An attacker can inject arbitrary SQL via the 'name' parameter.
     * Example: name=' OR 1=1 --
     */
    @GetMapping("/search")
    @SuppressWarnings("unchecked")
    public ResponseEntity<List<Product>> searchProducts(@RequestParam String name) {
        log.info("Searching for products with name: {}", name);

        // VULNERABLE: string concatenation in native SQL query
        String sql = "SELECT * FROM products WHERE name LIKE '%" + name + "%'";
        List<Product> results = entityManager.createNativeQuery(sql, Product.class)
                .getResultList();

        return ResponseEntity.ok(results);
    }

    // ============================================================
    // Bulk operations
    // ============================================================

    @PostMapping("/bulk")
    public ResponseEntity<Map<String, Object>> bulkCreateProducts(
            @RequestBody List<ProductRequest> requests) {

        List<Product> created = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        for (int i = 0; i < requests.size(); i++) {
            ProductRequest req = requests.get(i);
            try {
                // BUG: calling createProduct one-by-one in a loop (N+1 writes)
                // Should use batch insert
                Product product = new Product();
                product.setName(req.getName());
                product.setPrice(req.getPrice());
                product.setStockQuantity(req.getStockQuantity() != null ? req.getStockQuantity() : 0);
                product.setDescription(req.getDescription());
                product.setSku(req.getSku());
                product.setActive(true);

                Product saved = productRepository.save(product);
                created.add(saved);

                // Sending notification per product in loop — performance issue
                sendProductNotification(saved, "BULK_CREATED");
            } catch (Exception e) {
                errors.add("Row " + i + ": " + e.getMessage());
            }
        }

        Map<String, Object> response = new HashMap<>();
        response.put("created", created.size());
        response.put("errors", errors);
        response.put("total", requests.size());

        return ResponseEntity.ok(response);
    }

    // ============================================================
    // Category-based queries
    // ============================================================

    @GetMapping("/category/{categoryId}")
    public List<Product> getProductsByCategory(@PathVariable Long categoryId) {
        // BUG: inconsistent return type — returns bare List, not ResponseEntity
        return productService.getProductsByCategory(categoryId);
    }

    // ============================================================
    // Internal helpers (should be separate services)
    // ============================================================

    /**
     * Simulates sending an email notification.
     * BUG: synchronous call in request thread, should be async.
     */
    private void sendProductNotification(Product product, String action) {
        try {
            log.info("Sending email notification for product {} ({})", product.getName(), action);
            // Simulate HTTP call to email service
            Thread.sleep(100); // simulated latency
            log.info("Email sent successfully for product {}", product.getId());
        } catch (InterruptedException e) {
            log.error("Failed to send notification for product {}", product.getId());
            // BUG: swallows InterruptedException without restoring interrupt flag
        }
    }

    /**
     * Simulates tracking a product event in analytics.
     * BUG: synchronous, blocking, and directly in the controller.
     */
    private void trackProductEvent(Long productId, String event, Map<String, String> properties) {
        log.info("Tracking event: {} for product {} with properties: {}", event, productId, properties);
        try {
            // Simulate HTTP call to analytics service
            Thread.sleep(50); // simulated latency
        } catch (InterruptedException e) {
            // BUG: empty catch block
        }
    }
}
