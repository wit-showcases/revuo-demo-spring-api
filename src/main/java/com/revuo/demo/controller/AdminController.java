package com.revuo.demo.controller;

import com.revuo.demo.model.User;
import com.revuo.demo.repository.UserRepository;
import com.revuo.demo.service.ReportService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Admin dashboard controller.
 *
 * BUG: No @PreAuthorize or role check — accessible to any authenticated
 * (or even unauthenticated, given SecurityConfig) user.
 * BUG: Returns sensitive user data (passwords, tokens).
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private static final Logger log = LoggerFactory.getLogger(AdminController.class);

    private final UserRepository userRepository;
    private final ReportService reportService;

    /**
     * List all users.
     *
     * BUG: No role check — any user can access admin endpoints.
     * BUG: Returns full User entities including password, apiToken, resetToken.
     * Should use a DTO that excludes sensitive fields.
     */
    @GetMapping("/users")
    public ResponseEntity<List<User>> getAllUsers() {
        log.info("Admin: fetching all users");
        // BUG: returns User entity with password, apiToken, resetToken fields
        return ResponseEntity.ok(userRepository.findAll());
    }

    /**
     * Get user by ID.
     *
     * BUG: Returns sensitive fields (password, tokens).
     */
    @GetMapping("/users/{id}")
    public ResponseEntity<User> getUserById(@PathVariable Long id) {
        return userRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Update a user.
     *
     * BUG: Mass assignment — accepts full User entity as request body.
     * Client can set 'role', 'password', 'apiToken', 'active' directly.
     * Should use a DTO with only allowed update fields.
     */
    @PutMapping("/users/{id}")
    public ResponseEntity<User> updateUser(@PathVariable Long id, @RequestBody User userUpdate) {
        return userRepository.findById(id)
                .map(existing -> {
                    // BUG: blindly copies ALL fields from request body
                    if (userUpdate.getEmail() != null) {
                        existing.setEmail(userUpdate.getEmail());
                    }
                    if (userUpdate.getFullName() != null) {
                        existing.setFullName(userUpdate.getFullName());
                    }
                    if (userUpdate.getRole() != null) {
                        existing.setRole(userUpdate.getRole());
                    }
                    if (userUpdate.getPassword() != null) {
                        // BUG: stores password as plaintext — no hashing
                        existing.setPassword(userUpdate.getPassword());
                    }
                    existing.setActive(userUpdate.isActive());

                    User saved = userRepository.save(existing);
                    log.info("Admin: updated user {}", id);
                    return ResponseEntity.ok(saved);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Delete a user.
     *
     * BUG: No confirmation, no soft-delete, no cascade consideration.
     */
    @DeleteMapping("/users/{id}")
    public ResponseEntity<Void> deleteUser(@PathVariable Long id) {
        if (userRepository.existsById(id)) {
            userRepository.deleteById(id);
            log.info("Admin: deleted user {}", id);
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.notFound().build();
    }

    // ============================================================
    // Reports
    // ============================================================

    /**
     * Get sales report.
     *
     * BUG: Heavy computation in request thread — should be async or cached.
     */
    @GetMapping("/reports/sales")
    public ResponseEntity<Map<String, Object>> getSalesReport() {
        log.info("Admin: generating sales report");
        return ResponseEntity.ok(reportService.generateSalesReport());
    }

    /**
     * Get user activity report.
     *
     * BUG: N+1 queries inside ReportService.generateUserActivityReport().
     */
    @GetMapping("/reports/user-activity")
    public ResponseEntity<List<Map<String, Object>>> getUserActivityReport() {
        log.info("Admin: generating user activity report");
        return ResponseEntity.ok(reportService.generateUserActivityReport());
    }

    /**
     * Get product performance report.
     */
    @GetMapping("/reports/products")
    public ResponseEntity<List<Map<String, Object>>> getProductReport() {
        log.info("Admin: generating product report");
        return ResponseEntity.ok(reportService.generateProductReport());
    }

    /**
     * Get dashboard summary.
     *
     * BUG: Multiple full table scans per request.
     */
    @GetMapping("/dashboard")
    public ResponseEntity<Map<String, Object>> getDashboard() {
        log.info("Admin: generating dashboard summary");
        return ResponseEntity.ok(reportService.generateDashboardSummary());
    }

    /**
     * Export sales report as CSV.
     *
     * BUG: Loads all orders into memory for CSV generation.
     */
    @GetMapping("/reports/sales/export")
    public ResponseEntity<String> exportSalesReport() {
        log.info("Admin: exporting sales report as CSV");
        String csv = reportService.exportSalesReportCsv();
        return ResponseEntity.ok()
                .header("Content-Type", "text/csv")
                .header("Content-Disposition", "attachment; filename=sales-report.csv")
                .body(csv);
    }
}
