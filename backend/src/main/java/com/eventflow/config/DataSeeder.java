package com.eventflow.config;

import com.eventflow.domain.Product;
import com.eventflow.repository.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * Seeds a small demo catalogue on first start (only when the products table is
 * empty) so the shop is usable immediately.
 */
@Component
public class DataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final ProductRepository productRepository;

    public DataSeeder(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (productRepository.count() > 0) {
            return;
        }
        List<Product> seed = List.of(
                product("SKU-KEYB-001", "Mechanical Keyboard TKL", "Hot-swappable tenkeyless keyboard with PBT keycaps and RGB backlight.", "Peripherals", "129.00", 25),
                product("SKU-MOUSE-002", "Wireless Ergonomic Mouse", "Silent-click wireless mouse with 4000 DPI sensor and USB-C charging.", "Peripherals", "49.90", 40),
                product("SKU-MON-027", "27-inch 4K IPS Monitor", "Factory-calibrated 4K monitor with 98% DCI-P3 coverage and USB-C 90W power delivery.", "Displays", "429.00", 8),
                product("SKU-HEADS-003", "Noise Cancelling Headphones", "Over-ear ANC headphones with 40-hour battery life and multipoint Bluetooth.", "Audio", "199.00", 15),
                product("SKU-HUB-008", "USB-C 8-in-1 Hub", "Aluminium hub with HDMI 4K60, 2x USB-A, Ethernet, SD reader and 100W PD pass-through.", "Accessories", "59.00", 60),
                product("SKU-STAND-004", "Aluminium Laptop Stand", "Adjustable ventilated stand compatible with 11 to 17-inch laptops.", "Accessories", "39.50", 3),
                product("SKU-CAM-010", "1080p Streaming Webcam", "Auto-focus webcam with dual noise-reducing microphones and privacy shutter.", "Video", "79.00", 22),
                product("SKU-DOCK-012", "Thunderbolt 4 Dock", "Dual 4K display dock with 96W host charging, 2.5GbE and 4x USB-A ports.", "Docking", "289.00", 0));
        productRepository.saveAll(seed);
        log.info("Seeded {} demo products", seed.size());
    }

    private static Product product(String sku, String name, String description, String category, String price, int stock) {
        Product product = new Product();
        product.setSku(sku);
        product.setName(name);
        product.setDescription(description);
        product.setCategory(category);
        product.setPrice(new BigDecimal(price));
        product.setStockQuantity(stock);
        product.setActive(true);
        return product;
    }
}
