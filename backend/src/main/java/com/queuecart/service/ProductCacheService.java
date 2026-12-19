package com.queuecart.service;

import com.queuecart.dto.ProductResponse;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

/**
 * Cache-aside helper for the active product catalogue. Redis failures are
 * swallowed (cache miss) so the shop keeps working if Redis is unavailable.
 */
@Service
public class ProductCacheService {

    private static final Logger log = LoggerFactory.getLogger(ProductCacheService.class);
    public static final String ACTIVE_PRODUCTS_KEY = "queuecart:products:active";
    private static final Duration TTL = Duration.ofSeconds(60);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public ProductCacheService(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public List<ProductResponse> getActiveProducts() {
        try {
            String cached = redisTemplate.opsForValue().get(ACTIVE_PRODUCTS_KEY);
            if (cached == null) {
                return null;
            }
            return objectMapper.readValue(cached, new TypeReference<List<ProductResponse>>() {
            });
        } catch (Exception ex) {
            log.warn("Product cache read failed; falling back to database: {}", ex.getMessage());
            return null;
        }
    }

    public void putActiveProducts(List<ProductResponse> products) {
        try {
            redisTemplate.opsForValue().set(ACTIVE_PRODUCTS_KEY, objectMapper.writeValueAsString(products), TTL);
        } catch (Exception ex) {
            log.warn("Product cache write failed: {}", ex.getMessage());
        }
    }

    public void evictActiveProducts() {
        try {
            redisTemplate.delete(ACTIVE_PRODUCTS_KEY);
        } catch (Exception ex) {
            log.warn("Product cache eviction failed: {}", ex.getMessage());
        }
    }
}
