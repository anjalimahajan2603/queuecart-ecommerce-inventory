package com.queuecart.service;

import com.queuecart.domain.CartItem;
import com.queuecart.domain.Product;
import com.queuecart.domain.User;
import com.queuecart.dto.AddToCartRequest;
import com.queuecart.dto.CartItemResponse;
import com.queuecart.dto.CartResponse;
import com.queuecart.exception.BadRequestException;
import com.queuecart.exception.NotFoundException;
import com.queuecart.exception.UnprocessableEntityException;
import com.queuecart.repository.CartItemRepository;
import com.queuecart.repository.ProductRepository;
import com.queuecart.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class CartService {

    private static final int MAX_QUANTITY_PER_ITEM = 100;

    private final CartItemRepository cartItemRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;

    public CartService(CartItemRepository cartItemRepository, ProductRepository productRepository,
                       UserRepository userRepository) {
        this.cartItemRepository = cartItemRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public CartResponse getCart(UUID userId) {
        List<CartItem> items = cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId);
        List<CartItemResponse> responses = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (CartItem item : items) {
            Product product = item.getProduct();
            BigDecimal lineTotal = product.getPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
            total = total.add(lineTotal);
            responses.add(new CartItemResponse(
                    item.getId(),
                    product.getId(),
                    product.getSku(),
                    product.getName(),
                    product.getPrice(),
                    item.getQuantity(),
                    lineTotal,
                    product.getStockQuantity(),
                    product.isActive()));
        }
        return CartResponse.of(responses, total);
    }

    @Transactional
    public CartResponse addItem(UUID userId, AddToCartRequest request) {
        Product product = productRepository.findById(request.productId())
                .filter(Product::isActive)
                .orElseThrow(() -> new NotFoundException("Product not found"));
        CartItem existing = cartItemRepository.findByUserIdAndProductId(userId, product.getId()).orElse(null);
        int newQuantity = (existing == null ? 0 : existing.getQuantity()) + request.quantity();
        if (newQuantity > MAX_QUANTITY_PER_ITEM) {
            throw new BadRequestException("You can order at most " + MAX_QUANTITY_PER_ITEM + " units of one product");
        }
        ensureStock(product, newQuantity);
        if (existing == null) {
            CartItem item = new CartItem();
            item.setUser(userRepository.getReferenceById(userId));
            item.setProduct(product);
            item.setQuantity(newQuantity);
            cartItemRepository.save(item);
        } else {
            existing.setQuantity(newQuantity);
            cartItemRepository.save(existing);
        }
        return getCart(userId);
    }

    @Transactional
    public CartResponse updateItem(UUID userId, UUID itemId, int quantity) {
        CartItem item = cartItemRepository.findByIdAndUserId(itemId, userId)
                .orElseThrow(() -> new NotFoundException("Cart item not found"));
        Product product = productRepository.findById(item.getProduct().getId())
                .orElseThrow(() -> new NotFoundException("Product not found"));
        if (!product.isActive()) {
            throw new UnprocessableEntityException("This product is no longer available");
        }
        if (quantity > MAX_QUANTITY_PER_ITEM) {
            throw new BadRequestException("You can order at most " + MAX_QUANTITY_PER_ITEM + " units of one product");
        }
        ensureStock(product, quantity);
        item.setQuantity(quantity);
        cartItemRepository.save(item);
        return getCart(userId);
    }

    @Transactional
    public CartResponse removeItem(UUID userId, UUID itemId) {
        CartItem item = cartItemRepository.findByIdAndUserId(itemId, userId)
                .orElseThrow(() -> new NotFoundException("Cart item not found"));
        cartItemRepository.delete(item);
        cartItemRepository.flush();
        return getCart(userId);
    }

    @Transactional
    public CartResponse clear(UUID userId) {
        cartItemRepository.deleteByUserId(userId);
        return getCart(userId);
    }

    private void ensureStock(Product product, int requestedQuantity) {
        if (requestedQuantity > product.getStockQuantity()) {
            throw new UnprocessableEntityException(
                    "Only " + product.getStockQuantity() + " unit(s) of " + product.getName() + " are currently available");
        }
    }
}
