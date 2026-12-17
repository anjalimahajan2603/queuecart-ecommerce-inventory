package com.eventflow.web;

import com.eventflow.dto.AdminStatsResponse;
import com.eventflow.dto.DeadLetterResponse;
import com.eventflow.dto.OrderDetailResponse;
import com.eventflow.dto.OrderSummaryResponse;
import com.eventflow.dto.ProductRequest;
import com.eventflow.dto.ProductResponse;
import com.eventflow.dto.StockUpdateRequest;
import com.eventflow.dto.UpdateOrderStatusRequest;
import com.eventflow.service.AdminService;
import com.eventflow.service.OrderService;
import com.eventflow.service.ProductService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService adminService;
    private final ProductService productService;
    private final OrderService orderService;

    public AdminController(AdminService adminService, ProductService productService, OrderService orderService) {
        this.adminService = adminService;
        this.productService = productService;
        this.orderService = orderService;
    }

    @GetMapping("/stats")
    public AdminStatsResponse stats() {
        return adminService.stats();
    }

    @GetMapping("/dead-letters")
    public List<DeadLetterResponse> deadLetters() {
        return adminService.deadLetters();
    }

    @GetMapping("/products")
    public List<ProductResponse> listProducts() {
        return productService.listAll();
    }

    @PostMapping("/products")
    public ResponseEntity<ProductResponse> createProduct(@Valid @RequestBody ProductRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(productService.create(request));
    }

    @PutMapping("/products/{id}")
    public ProductResponse updateProduct(@PathVariable UUID id, @Valid @RequestBody ProductRequest request) {
        return productService.update(id, request);
    }

    @PatchMapping("/products/{id}/stock")
    public ProductResponse updateStock(@PathVariable UUID id, @Valid @RequestBody StockUpdateRequest request) {
        return productService.updateStock(id, request.stockQuantity());
    }

    @GetMapping("/orders")
    public List<OrderSummaryResponse> listOrders() {
        return orderService.listAll();
    }

    @GetMapping("/orders/{id}")
    public OrderDetailResponse getOrder(@PathVariable UUID id) {
        return orderService.getAny(id);
    }

    @PatchMapping("/orders/{id}/status")
    public OrderDetailResponse updateOrderStatus(@PathVariable UUID id,
                                                 @Valid @RequestBody UpdateOrderStatusRequest request) {
        return orderService.adminUpdateStatus(id, request.status());
    }
}
