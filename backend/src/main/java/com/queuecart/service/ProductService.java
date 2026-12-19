package com.queuecart.service;

import com.queuecart.domain.Product;
import com.queuecart.dto.ProductRequest;
import com.queuecart.dto.ProductResponse;
import com.queuecart.exception.ConflictException;
import com.queuecart.exception.NotFoundException;
import com.queuecart.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final ProductCacheService productCacheService;

    public ProductService(ProductRepository productRepository, ProductCacheService productCacheService) {
        this.productRepository = productRepository;
        this.productCacheService = productCacheService;
    }

    /**
     * Shop catalogue: Redis cache-aside with a 60s TTL. Not transactional so
     * that the cache round-trip does not hold a database connection.
     */
    public List<ProductResponse> listActive() {
        List<ProductResponse> cached = productCacheService.getActiveProducts();
        if (cached != null) {
            return cached;
        }
        List<ProductResponse> products = loadActiveFromDb();
        productCacheService.putActiveProducts(products);
        return products;
    }

    @Transactional(readOnly = true)
    public List<ProductResponse> loadActiveFromDb() {
        return productRepository.findByActiveTrueOrderByNameAsc().stream()
                .map(ProductResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ProductResponse> listAll() {
        return productRepository.findAllByOrderByNameAsc().stream()
                .map(ProductResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public ProductResponse get(UUID id) {
        return productRepository.findById(id)
                .filter(Product::isActive)
                .map(ProductResponse::from)
                .orElseThrow(() -> new NotFoundException("Product not found"));
    }

    @Transactional
    public ProductResponse create(ProductRequest request) {
        String sku = request.sku().trim();
        if (productRepository.existsBySkuIgnoreCase(sku)) {
            throw new ConflictException("A product with SKU " + sku + " already exists");
        }
        Product product = new Product();
        apply(product, request);
        product.setSku(sku);
        Product saved = productRepository.save(product);
        productCacheService.evictActiveProducts();
        return ProductResponse.from(saved);
    }

    @Transactional
    public ProductResponse update(UUID id, ProductRequest request) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Product not found"));
        String sku = request.sku().trim();
        if (!product.getSku().equalsIgnoreCase(sku) && productRepository.existsBySkuIgnoreCase(sku)) {
            throw new ConflictException("A product with SKU " + sku + " already exists");
        }
        apply(product, request);
        product.setSku(sku);
        Product saved = productRepository.save(product);
        productCacheService.evictActiveProducts();
        return ProductResponse.from(saved);
    }

    @Transactional
    public ProductResponse updateStock(UUID id, int stockQuantity) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Product not found"));
        product.setStockQuantity(stockQuantity);
        Product saved = productRepository.save(product);
        productCacheService.evictActiveProducts();
        return ProductResponse.from(saved);
    }

    private void apply(Product product, ProductRequest request) {
        product.setName(request.name().trim());
        product.setDescription(request.description());
        product.setCategory(request.category());
        product.setPrice(request.price());
        product.setStockQuantity(request.stockQuantity());
        product.setActive(request.active() == null || request.active());
    }
}
