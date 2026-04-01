package com.revuo.demo.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * Request DTO for creating and updating products.
 */
@Data
public class ProductRequest {

    private String name;

    private String description;

    private BigDecimal price;

    private Integer stockQuantity;

    private String sku;

    private String imageUrl;

    private Long categoryId;

    private Boolean active;
}
