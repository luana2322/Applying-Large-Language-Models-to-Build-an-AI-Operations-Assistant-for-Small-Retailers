package com.retail.assistant.controller.catalog;

import com.retail.assistant.domain.entity.catalog.Category;
import com.retail.assistant.domain.entity.catalog.Product;
import com.retail.assistant.domain.entity.inventory.Inventory;
import com.retail.assistant.domain.repository.catalog.CategoryRepository;
import com.retail.assistant.domain.repository.catalog.ProductRepository;
import com.retail.assistant.domain.repository.inventory.InventoryRepository;
import com.retail.assistant.security.RoleCheckUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class ProductCompatController {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final InventoryRepository inventoryRepository;
    private final JdbcTemplate jdbcTemplate;

    public ProductCompatController(ProductRepository productRepository,
                                   CategoryRepository categoryRepository,
                                   InventoryRepository inventoryRepository,
                                   JdbcTemplate jdbcTemplate) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.inventoryRepository = inventoryRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/products")
    public ResponseEntity<Map<String, Object>> getProducts(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String status) {

        // Query real-time total stock by product
        Map<Long, Double> stockByProduct = new HashMap<>();
        try {
            List<Map<String, Object>> stockRows = jdbcTemplate.queryForList("""
                SELECT product_id, COALESCE(SUM(quantity), 0) as total_qty
                FROM inventory
                GROUP BY product_id
            """);
            for (Map<String, Object> sr : stockRows) {
                Long pId = ((Number) sr.get("product_id")).longValue();
                double tq = ((Number) sr.get("total_qty")).doubleValue();
                stockByProduct.put(pId, tq);
            }
        } catch (Exception ignored) {}

        List<Product> all = productRepository.findAll();
        List<Map<String, Object>> items = new ArrayList<>();

        for (Product p : all) {
            if (search != null && !search.isBlank()) {
                String q = search.toLowerCase();
                boolean match = (p.getName() != null && p.getName().toLowerCase().contains(q)) ||
                                (p.getSku() != null && p.getSku().toLowerCase().contains(q)) ||
                                (p.getBarcode() != null && p.getBarcode().toLowerCase().contains(q));
                if (!match) continue;
            }
            if (categoryId != null && p.getCategoryEntity() != null && !Objects.equals(p.getCategoryEntity().getId(), categoryId)) {
                continue;
            }
            if (status != null && !status.isBlank() && !Objects.equals(p.getStatus(), status)) {
                continue;
            }

            Map<String, Object> item = new HashMap<>();
            item.put("id", p.getId());
            item.put("skuCode", p.getSku() != null ? p.getSku() : "");
            item.put("barcode", p.getBarcode());
            item.put("name", p.getName() != null ? p.getName() : "");
            item.put("categoryId", p.getCategoryEntity() != null ? p.getCategoryEntity().getId() : null);
            item.put("categoryName", p.getCategoryEntity() != null ? p.getCategoryEntity().getName() : (p.getCategoryName() != null ? p.getCategoryName() : ""));
            item.put("imageUrl", p.getImageUrl());
            item.put("status", p.getStatus() != null ? p.getStatus() : "ACTIVE");
            
            // Current real-time stock
            double stock = stockByProduct.getOrDefault(p.getId(), 0.0);
            item.put("currentStock", (int) Math.round(stock));
            item.put("currentPrice", p.getSellingPrice() != null ? p.getSellingPrice() : 0.0);
            item.put("createdAt", p.getCreatedAt() != null ? p.getCreatedAt().toString() : "");
            item.put("updatedAt", p.getUpdatedAt() != null ? p.getUpdatedAt().toString() : "");

            items.add(item);
        }

        Map<String, Object> res = new HashMap<>();
        res.put("items", items);
        res.put("page", page);
        res.put("limit", limit);
        res.put("total", items.size());

        Map<String, Object> envelope = new HashMap<>();
        envelope.put("success", true);
        envelope.put("data", res);

        return ResponseEntity.ok(envelope);
    }

    @GetMapping("/products/{id}")
    public ResponseEntity<Map<String, Object>> getProductById(@PathVariable Long id) {
        Product p = productRepository.findById(id).orElse(null);
        if (p == null) {
            Map<String, Object> err = new HashMap<>();
            err.put("success", false);
            err.put("message", "Sản phẩm không tồn tại");
            return ResponseEntity.status(404).body(err);
        }

        Map<String, Object> dto = new HashMap<>();
        dto.put("id", p.getId());
        dto.put("skuCode", p.getSku() != null ? p.getSku() : "");
        dto.put("barcode", p.getBarcode());
        dto.put("name", p.getName() != null ? p.getName() : "");
        dto.put("categoryId", p.getCategoryEntity() != null ? p.getCategoryEntity().getId() : null);
        dto.put("categoryName", p.getCategoryEntity() != null ? p.getCategoryEntity().getName() : (p.getCategoryName() != null ? p.getCategoryName() : ""));
        dto.put("description", p.getDescription());
        dto.put("weight", p.getWeight());
        dto.put("status", p.getStatus());
        dto.put("imageUrl", p.getImageUrl());
        dto.put("createdAt", p.getCreatedAt() != null ? p.getCreatedAt().toString() : "");
        dto.put("updatedAt", p.getUpdatedAt() != null ? p.getUpdatedAt().toString() : "");
        dto.put("units", List.of(
            Map.of("id", 1, "unitName", p.getUnit() != null ? p.getUnit() : "Cái", "conversionRate", 1.0, "isBaseUnit", true, "currentCostPrice", p.getCostPrice() != null ? p.getCostPrice() : 0.0, "currentSalePrice", p.getSellingPrice() != null ? p.getSellingPrice() : 0.0)
        ));
        dto.put("images", p.getImageUrl() != null ? List.of(Map.of("id", 1, "url", p.getImageUrl(), "sortOrder", 1, "isPrimary", true)) : List.of());

        Map<String, Object> envelope = new HashMap<>();
        envelope.put("success", true);
        envelope.put("data", dto);

        return ResponseEntity.ok(envelope);
    }

    // BR-04: Mỗi lần đổi giá vốn hoặc giá bán tạo một bản ghi lịch sử giá
    @PatchMapping("/products/{id}")
    @Transactional(rollbackFor = Exception.class)
    public ResponseEntity<Map<String, Object>> patchProduct(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {
        boolean isTryingToChangePrice = body.containsKey("costPrice") || body.containsKey("cost_price")
                || body.containsKey("salePrice") || body.containsKey("sellingPrice") || body.containsKey("selling_price");
        if (isTryingToChangePrice && !RoleCheckUtils.isOwner(request)) {
            return RoleCheckUtils.forbidden("Nhân viên không có quyền thay đổi giá vốn hoặc giá bán sản phẩm!");
        }
        Product p = productRepository.findById(id).orElse(null);
        if (p == null) {
            return ResponseEntity.status(404).body(Map.of("success", false, "message", "Sản phẩm không tồn tại"));
        }

        double oldCost = p.getCostPrice() != null ? p.getCostPrice() : 0.0;
        double oldSale = p.getSellingPrice() != null ? p.getSellingPrice() : 0.0;

        boolean priceChanged = false;
        double newCost = oldCost;
        double newSale = oldSale;

        if (body.containsKey("costPrice") && body.get("costPrice") instanceof Number) {
            newCost = ((Number) body.get("costPrice")).doubleValue();
            p.setCostPrice(newCost);
            priceChanged = true;
        } else if (body.containsKey("cost_price") && body.get("cost_price") instanceof Number) {
            newCost = ((Number) body.get("cost_price")).doubleValue();
            p.setCostPrice(newCost);
            priceChanged = true;
        }

        if (body.containsKey("salePrice") && body.get("salePrice") instanceof Number) {
            newSale = ((Number) body.get("salePrice")).doubleValue();
            p.setSellingPrice(newSale);
            priceChanged = true;
        } else if (body.containsKey("sellingPrice") && body.get("sellingPrice") instanceof Number) {
            newSale = ((Number) body.get("sellingPrice")).doubleValue();
            p.setSellingPrice(newSale);
            priceChanged = true;
        } else if (body.containsKey("selling_price") && body.get("selling_price") instanceof Number) {
            newSale = ((Number) body.get("selling_price")).doubleValue();
            p.setSellingPrice(newSale);
            priceChanged = true;
        }

        if (body.containsKey("name") && body.get("name") != null) {
            p.setName(body.get("name").toString());
        }
        if (body.containsKey("skuCode") && body.get("skuCode") != null) {
            p.setSku(body.get("skuCode").toString());
        }
        if (body.containsKey("barcode")) {
            p.setBarcode(body.get("barcode") != null ? body.get("barcode").toString() : null);
        }
        if (body.containsKey("description")) {
            p.setDescription(body.get("description") != null ? body.get("description").toString() : null);
        }
        if (body.containsKey("status") && body.get("status") != null) {
            p.setStatus(body.get("status").toString().toUpperCase());
        }

        productRepository.save(p);

        // BR-04: Lưu lịch sử giá vào product_price_history
        if (priceChanged) {
            jdbcTemplate.update("""
                INSERT INTO product_price_history (product_id, cost_price, sale_price, effective_date, created_at)
                VALUES (?, ?, ?, CURRENT_DATE, NOW())
            """, id, BigDecimal.valueOf(newCost), BigDecimal.valueOf(newSale));
        }

        return getProductById(id);
    }

    @PutMapping("/products/{id}")
    @Transactional(rollbackFor = Exception.class)
    public ResponseEntity<Map<String, Object>> updateProduct(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {
        return patchProduct(id, body, request);
    }

    @GetMapping("/products/{id}/price-history")
    public ResponseEntity<Map<String, Object>> getProductPriceHistory(@PathVariable Long id) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
            SELECT id, product_id, cost_price, sale_price, effective_date, created_at
            FROM product_price_history
            WHERE product_id = ?
            ORDER BY effective_date DESC, created_at DESC
        """, id);

        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> item = new HashMap<>();
            item.put("id", r.get("id"));
            item.put("productId", r.get("product_id"));
            item.put("costPrice", r.get("cost_price"));
            item.put("salePrice", r.get("sale_price"));
            item.put("effectiveDate", r.get("effective_date") != null ? r.get("effective_date").toString() : "");
            item.put("createdAt", r.get("created_at") != null ? r.get("created_at").toString() : "");
            items.add(item);
        }

        return ResponseEntity.ok(Map.of("success", true, "data", items));
    }
}
