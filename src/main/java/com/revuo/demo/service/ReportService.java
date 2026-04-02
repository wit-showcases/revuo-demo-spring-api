package com.revuo.demo.service;

import com.revuo.demo.model.Order;
import com.revuo.demo.model.Product;
import com.revuo.demo.model.User;
import com.revuo.demo.repository.OrderRepository;
import com.revuo.demo.repository.ProductRepository;
import com.revuo.demo.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Report generation service.
 *
 * BUG: 300+ line god class — formatting, aggregation, and export all in one class.
 * BUG: Loads entire tables into memory for aggregation (should use SQL GROUP BY).
 * BUG: All computations are synchronous and blocking.
 */
@Service
@RequiredArgsConstructor
public class ReportService {

    private static final Logger log = LoggerFactory.getLogger(ReportService.class);

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;

    // ============================================================
    // Sales Report — loads ALL orders into memory
    // ============================================================

    /**
     * Generate a sales summary report.
     *
     * BUG: Loads ALL orders from database, then aggregates in Java.
     * Should use SQL GROUP BY / aggregate queries instead.
     * Will cause OOM on large datasets.
     */
    public Map<String, Object> generateSalesReport() {
        log.info("Generating sales report...");

        // BUG: loads entire orders table
        List<Order> allOrders = orderRepository.findAll();

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("generatedAt", LocalDateTime.now().toString());
        report.put("totalOrders", allOrders.size());

        // BUG: aggregation in Java instead of SQL
        BigDecimal totalRevenue = allOrders.stream()
                .filter(o -> o.getTotalAmount() != null)
                .map(Order::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        report.put("totalRevenue", totalRevenue);

        // Average order value
        if (!allOrders.isEmpty()) {
            BigDecimal avgOrderValue = totalRevenue.divide(
                    BigDecimal.valueOf(allOrders.size()), 2, RoundingMode.HALF_UP);
            report.put("averageOrderValue", avgOrderValue);
        }

        // BUG: GROUP BY status in Java instead of SQL
        Map<String, Long> ordersByStatus = allOrders.stream()
                .collect(Collectors.groupingBy(Order::getStatus, Collectors.counting()));
        report.put("ordersByStatus", ordersByStatus);

        // BUG: GROUP BY date in Java instead of SQL
        Map<String, Long> ordersByDate = allOrders.stream()
                .filter(o -> o.getCreatedAt() != null)
                .collect(Collectors.groupingBy(
                        o -> o.getCreatedAt().toLocalDate().toString(),
                        Collectors.counting()));
        report.put("ordersByDate", new TreeMap<>(ordersByDate));

        // Revenue by date
        Map<String, BigDecimal> revenueByDate = allOrders.stream()
                .filter(o -> o.getCreatedAt() != null && o.getTotalAmount() != null)
                .collect(Collectors.groupingBy(
                        o -> o.getCreatedAt().toLocalDate().toString(),
                        Collectors.reducing(BigDecimal.ZERO, Order::getTotalAmount, BigDecimal::add)));
        report.put("revenueByDate", new TreeMap<>(revenueByDate));

        log.info("Sales report generated: {} orders, {} revenue", allOrders.size(), totalRevenue);
        return report;
    }

    // ============================================================
    // User Activity Report — N+1 queries
    // ============================================================

    /**
     * Generate per-user activity report.
     *
     * BUG: N+1 query — loads all users, then queries orders for EACH user.
     * Should use a single JOIN query.
     */
    public List<Map<String, Object>> generateUserActivityReport() {
        log.info("Generating user activity report...");

        // Load all users
        List<User> allUsers = userRepository.findAll();
        List<Map<String, Object>> userReports = new ArrayList<>();

        for (User user : allUsers) {
            Map<String, Object> userReport = new LinkedHashMap<>();
            userReport.put("userId", user.getId());
            userReport.put("email", user.getEmail());
            userReport.put("fullName", user.getFullName());

            // BUG: N+1 — separate query per user
            List<Order> userOrders = orderRepository.findByUserId(user.getId());
            userReport.put("totalOrders", userOrders.size());

            BigDecimal userRevenue = userOrders.stream()
                    .filter(o -> o.getTotalAmount() != null)
                    .map(Order::getTotalAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            userReport.put("totalSpent", userRevenue);

            // Last order date
            userOrders.stream()
                    .map(Order::getCreatedAt)
                    .filter(Objects::nonNull)
                    .max(LocalDateTime::compareTo)
                    .ifPresent(d -> userReport.put("lastOrderDate", d.toString()));

            userReports.add(userReport);
        }

        // Sort by total spent descending
        userReports.sort((a, b) -> {
            BigDecimal spentA = (BigDecimal) a.getOrDefault("totalSpent", BigDecimal.ZERO);
            BigDecimal spentB = (BigDecimal) b.getOrDefault("totalSpent", BigDecimal.ZERO);
            return spentB.compareTo(spentA);
        });

        return userReports;
    }

    // ============================================================
    // Product Performance Report
    // ============================================================

    /**
     * Generate product performance report.
     *
     * BUG: Loads all products, accesses lazy-loaded category for each.
     */
    public List<Map<String, Object>> generateProductReport() {
        log.info("Generating product performance report...");

        List<Product> allProducts = productRepository.findAll();
        List<Map<String, Object>> productReports = new ArrayList<>();

        for (Product product : allProducts) {
            Map<String, Object> productReport = new LinkedHashMap<>();
            productReport.put("productId", product.getId());
            productReport.put("name", product.getName());
            productReport.put("price", product.getPrice());
            productReport.put("stockQuantity", product.getStockQuantity());
            productReport.put("active", product.isActive());

            // BUG: lazy load trigger — N+1 for category name
            if (product.getCategory() != null) {
                productReport.put("category", product.getCategory().getName());
            }

            productReports.add(productReport);
        }

        return productReports;
    }

    // ============================================================
    // CSV Export — formatting logic in service class
    // ============================================================

    /**
     * Export sales report as CSV string.
     *
     * BUG: CSV formatting logic mixed into service class.
     * Should be in a separate formatter/exporter utility.
     * BUG: No proper CSV escaping for fields containing commas or quotes.
     */
    public String exportSalesReportCsv() {
        List<Order> allOrders = orderRepository.findAll();

        StringBuilder csv = new StringBuilder();
        csv.append("Order ID,Customer Email,Customer Name,Status,Total Amount,Created At\n");

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        for (Order order : allOrders) {
            // BUG: no CSV escaping — fields with commas will break the format
            csv.append(order.getId()).append(",");
            csv.append(order.getCustomerEmail()).append(",");
            csv.append(order.getCustomerName() != null ? order.getCustomerName() : "").append(",");
            csv.append(order.getStatus()).append(",");
            csv.append(order.getTotalAmount() != null ? order.getTotalAmount() : "0").append(",");
            csv.append(order.getCreatedAt() != null ? order.getCreatedAt().format(formatter) : "")
                    .append("\n");
        }

        return csv.toString();
    }

    // ============================================================
    // Dashboard Summary — heavy computation in request thread
    // ============================================================

    /**
     * Generate a dashboard summary with multiple aggregations.
     *
     * BUG: Multiple full table scans + heavy computation in request thread.
     * Should be pre-computed or cached.
     */
    public Map<String, Object> generateDashboardSummary() {
        Map<String, Object> dashboard = new LinkedHashMap<>();

        // BUG: Three full table scans
        List<Order> allOrders = orderRepository.findAll();
        List<Product> allProducts = productRepository.findAll();
        List<User> allUsers = userRepository.findAll();

        dashboard.put("totalUsers", allUsers.size());
        dashboard.put("totalProducts", allProducts.size());
        dashboard.put("totalOrders", allOrders.size());
        dashboard.put("activeProducts", allProducts.stream().filter(Product::isActive).count());

        BigDecimal totalRevenue = allOrders.stream()
                .filter(o -> o.getTotalAmount() != null)
                .map(Order::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        dashboard.put("totalRevenue", totalRevenue);

        // Orders in last 7 days
        LocalDateTime sevenDaysAgo = LocalDateTime.now().minusDays(7);
        long recentOrders = allOrders.stream()
                .filter(o -> o.getCreatedAt() != null && o.getCreatedAt().isAfter(sevenDaysAgo))
                .count();
        dashboard.put("ordersLast7Days", recentOrders);

        // Top 5 customers by spend
        Map<String, BigDecimal> customerSpend = allOrders.stream()
                .filter(o -> o.getCustomerEmail() != null && o.getTotalAmount() != null)
                .collect(Collectors.groupingBy(
                        Order::getCustomerEmail,
                        Collectors.reducing(BigDecimal.ZERO, Order::getTotalAmount, BigDecimal::add)));

        List<Map.Entry<String, BigDecimal>> topCustomers = customerSpend.entrySet().stream()
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed())
                .limit(5)
                .collect(Collectors.toList());

        dashboard.put("topCustomers", topCustomers.stream()
                .map(e -> Map.of("email", e.getKey(), "totalSpent", e.getValue()))
                .collect(Collectors.toList()));

        dashboard.put("generatedAt", LocalDateTime.now().toString());
        return dashboard;
    }
}
