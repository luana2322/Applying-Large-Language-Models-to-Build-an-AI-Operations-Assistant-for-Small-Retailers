package com.retail.assistant.domain.service.sales;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class CheckoutService {

    private static final Logger log = LoggerFactory.getLogger(CheckoutService.class);

    private final JdbcTemplate jdbcTemplate;

    public CheckoutService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> processRetailCheckout(Map<String, Object> body, Long currentUserId) {
        return processRetailCheckout(body, currentUserId, "STAFF");
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> processRetailCheckout(Map<String, Object> body, Long currentUserId, String userRole) {
        if (body == null) {
            throw new IllegalArgumentException("Dữ liệu thanh toán không được để trống");
        }

        String normRole = (userRole != null ? userRole : "STAFF").toUpperCase().replace("ROLE_", "");
        boolean isOwner = normRole.contains("OWNER") || normRole.contains("ADMIN");

        List<?> rawLines = body.get("lines") instanceof List ? (List<?>) body.get("lines") : Collections.emptyList();
        if (rawLines.isEmpty()) {
            throw new IllegalArgumentException("Đơn hàng phải chứa ít nhất một sản phẩm");
        }

        // 1. Thông tin khách hàng & Công trình
        Integer customerId = null;
        String customerName = "Khách mua lẻ tại quầy";
        if (body.get("customerId") instanceof Number) {
            customerId = ((Number) body.get("customerId")).intValue();
            try {
                String cSql = "SELECT name FROM customers WHERE id = ?";
                List<String> names = jdbcTemplate.queryForList(cSql, String.class, customerId);
                if (!names.isEmpty() && names.get(0) != null) {
                    customerName = names.get(0);
                }
            } catch (Exception ignored) {}
        }

        Long projectId = null;
        if (body.get("projectId") instanceof Number) {
            projectId = ((Number) body.get("projectId")).longValue();
        }

        String notes = body.containsKey("notes") && body.get("notes") != null
                ? body.get("notes").toString() : "Bán lẻ tại quầy POS";
        String paymentStatus = body.containsKey("paymentStatus") && body.get("paymentStatus") != null
                ? body.get("paymentStatus").toString() : "Paid";
        double discount = body.get("discountAmount") instanceof Number
                ? ((Number) body.get("discountAmount")).doubleValue() : 0.0;

        // Sinh mã đơn hàng an toàn
        String datePrefix = LocalDate.now().format(DateTimeFormatter.ofPattern("yyMMdd"));
        String randomSuffix = String.format("%04d", (System.currentTimeMillis() % 10000));
        String orderCode = "HD-" + datePrefix + "-" + randomSuffix;

        double totalAmount = 0.0;
        List<Map<String, Object>> processedLines = new ArrayList<>();

        // 2. Duyệt từng dòng sản phẩm, kiểm tra tồn kho & trừ kho nguyên tử
        for (Object item : rawLines) {
            if (!(item instanceof Map)) continue;
            Map<?, ?> lineMap = (Map<?, ?>) item;

            if (!(lineMap.get("productId") instanceof Number)) {
                throw new IllegalArgumentException("Dòng đơn hàng thiếu productId hợp lệ");
            }
            int productId = ((Number) lineMap.get("productId")).intValue();
            double quantity = lineMap.get("quantity") instanceof Number
                    ? ((Number) lineMap.get("quantity")).doubleValue() : 1.0;

            if (quantity <= 0) {
                throw new IllegalArgumentException("Số lượng sản phẩm ID " + productId + " phải lớn hơn 0");
            }

            // Lấy thông tin sản phẩm chuẩn từ DB
            String pSql = """
                SELECT p.id, p.name, p.sku_code, COALESCE(p.selling_price, 0) as selling_price, p.status,
                       u.id as unit_id, COALESCE(u.unit_name, p.unit, 'Cái') as unit_name
                FROM products p
                LEFT JOIN product_units u ON p.id = u.product_id AND u.is_base_unit = true
                WHERE p.id = ? AND p.deleted_at IS NULL
            """;
            List<Map<String, Object>> pRows = jdbcTemplate.queryForList(pSql, productId);
            if (pRows.isEmpty()) {
                throw new IllegalStateException("Sản phẩm ID " + productId + " không tồn tại hoặc đã ngừng kinh doanh");
            }

            Map<String, Object> pRow = pRows.get(0);
            String pName = (String) pRow.get("name");
            String sku = (String) pRow.get("sku_code");
            Integer unitId = pRow.get("unit_id") instanceof Number ? ((Number) pRow.get("unit_id")).intValue() : null;
            String unitName = pRow.get("unit_name") != null ? (String) pRow.get("unit_name") : "Cái";

            double basePrice = pRow.get("selling_price") instanceof Number
                    ? ((Number) pRow.get("selling_price")).doubleValue() : 0.0;
            
            // Server-side Price Verification (S4, P-06):
            // Tra cứu giá niêm yết từ CSDL, nhân viên không được tự ý giảm đơn giá nếu không phải Owner
            double unitPrice = basePrice;
            if (lineMap.get("unitPrice") instanceof Number) {
                double clientPrice = ((Number) lineMap.get("unitPrice")).doubleValue();
                if (clientPrice < basePrice) {
                    if (!isOwner) {
                        throw new IllegalArgumentException("Nhân viên không có quyền tự ý sửa giá sản phẩm '" + pName + 
                            "' thấp hơn giá niêm yết (" + String.format("%,.0f đ", basePrice) + "). Vui lòng liên hệ Chủ cửa hàng phê duyệt!");
                    }
                    unitPrice = clientPrice;
                } else if (clientPrice > 0) {
                    unitPrice = clientPrice;
                }
            }

            double lineTotal = unitPrice * quantity;
            totalAmount += lineTotal;

            // Kiểm tra quy đổi đơn vị (ví dụ cuộn -> mét, cây -> mét)
            double conversionRate = 1.0;
            String reqUnit = lineMap.get("unitName") != null ? lineMap.get("unitName").toString().trim() : "";
            if (lineMap.get("unitId") instanceof Number) {
                int uId = ((Number) lineMap.get("unitId")).intValue();
                try {
                    List<BigDecimal> rates = jdbcTemplate.queryForList("SELECT conversion_rate FROM product_units WHERE id = ? AND product_id = ?", BigDecimal.class, uId, productId);
                    if (!rates.isEmpty() && rates.get(0) != null) {
                        conversionRate = rates.get(0).doubleValue();
                    }
                } catch (Exception ignored) {}
            } else if (!reqUnit.isEmpty() && !reqUnit.equalsIgnoreCase(unitName)) {
                try {
                    List<BigDecimal> rates = jdbcTemplate.queryForList("""
                        SELECT conversion_rate FROM product_units
                        WHERE product_id = ? AND LOWER(unit_name) = LOWER(?)
                        LIMIT 1
                    """, BigDecimal.class, productId, reqUnit);
                    if (!rates.isEmpty() && rates.get(0) != null) {
                        conversionRate = rates.get(0).doubleValue();
                    } else {
                        List<BigDecimal> convRates = jdbcTemplate.queryForList("""
                            SELECT conversion_rate FROM product_unit_conversions
                            WHERE product_id = ? AND LOWER(packaging_unit) = LOWER(?)
                            LIMIT 1
                        """, BigDecimal.class, productId, reqUnit);
                        if (!convRates.isEmpty() && convRates.get(0) != null) {
                            conversionRate = convRates.get(0).doubleValue();
                        }
                    }
                } catch (Exception ignored) {}
            }
            double baseDeductQty = quantity * conversionRate;

            // Khóa dòng và kiểm tra tồn kho tổng
            Double totalStock = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0) FROM inventory WHERE product_id = ?",
                Double.class, productId
            );
            if (totalStock == null || totalStock < baseDeductQty) {
                throw new IllegalStateException("Sản phẩm '" + pName + "' (SKU: " + sku + ") không đủ tồn kho! "
                        + "Hiện có: " + (totalStock != null ? totalStock : 0) + ", cần xuất: " + baseDeductQty);
            }

            // Trừ kho FIFO an toàn (FOR UPDATE để tránh race condition bán âm kho)
            List<Map<String, Object>> invRows = jdbcTemplate.queryForList("""
                SELECT id, quantity FROM inventory
                WHERE product_id = ? AND quantity > 0
                ORDER BY id ASC
                FOR UPDATE
            """, productId);

            double remainingToDeduct = baseDeductQty;
            for (Map<String, Object> inv : invRows) {
                if (remainingToDeduct <= 0) break;
                long invId = ((Number) inv.get("id")).longValue();
                double availableInBatch = ((Number) inv.get("quantity")).doubleValue();
                double deduct = Math.min(availableInBatch, remainingToDeduct);

                int affected = jdbcTemplate.update(
                    "UPDATE inventory SET quantity = quantity - ?, updated_at = NOW() WHERE id = ? AND quantity >= ?",
                    deduct, invId, deduct
                );
                if (affected == 0) {
                    throw new IllegalStateException("Xung đột đồng thời khi cập nhật tồn kho cho sản phẩm " + pName);
                }
                remainingToDeduct -= deduct;
            }

            if (remainingToDeduct > 0.0001) {
                throw new IllegalStateException("Không thể trừ đủ tồn kho cho sản phẩm " + pName);
            }

            // Ghi nhật ký xuất kho vào inventory_log
            try {
                jdbcTemplate.update("""
                    INSERT INTO inventory_log (product_id, action_type, quantity_change, unit_id, user_id, reference_note, created_at)
                    VALUES (?, 'OUT', ?, ?, ?, ?, NOW())
                """, productId, -baseDeductQty, unitId, currentUserId != null ? currentUserId : 1, "Bán lẻ POS đơn: " + orderCode);
            } catch (Exception ex) {
                log.warn("Lỗi ghi inventory_log: {}", ex.getMessage());
            }

            Map<String, Object> lineObj = new LinkedHashMap<>();
            lineObj.put("id", processedLines.size() + 1);
            lineObj.put("productId", productId);
            lineObj.put("productName", pName);
            lineObj.put("skuCode", sku);
            lineObj.put("quantity", quantity);
            lineObj.put("unitName", !reqUnit.isEmpty() ? reqUnit : unitName);
            lineObj.put("unitPrice", unitPrice);
            lineObj.put("lineTotal", lineTotal);
            lineObj.put("totalPrice", lineTotal);
            processedLines.add(lineObj);
        }

        // Server-side Discount Threshold Check (S4, P-05, P-06):
        // Chiết khấu tối đa cho Staff là 5% tổng giá trị đơn hàng
        if (discount > 0 && totalAmount > 0) {
            double discountRate = discount / totalAmount;
            if (!isOwner && discountRate > 0.0501) {
                throw new IllegalArgumentException("Nhân viên chỉ được áp dụng chiết khấu tối đa 5% (hiện tại: " + 
                    String.format("%.1f%%", discountRate * 100.0) + "). Chiết khấu vượt ngưỡng cần Chủ cửa hàng (Owner) phê duyệt!");
            }
        }

        double finalAmount = Math.max(0.0, totalAmount - discount);
        double paidAmount = finalAmount;
        if (body.get("paidAmount") instanceof Number) {
            paidAmount = Math.min(finalAmount, ((Number) body.get("paidAmount")).doubleValue());
        } else if ("DEBT".equalsIgnoreCase(paymentStatus) || "UNPAID".equalsIgnoreCase(paymentStatus)) {
            paidAmount = 0.0;
        }

        double debtRemaining = finalAmount - paidAmount;

        // Bán nợ công trình (F-09, B1, BR-05):
        // Kiểm tra hạn mức nợ và trạng thái khách hàng trước khi ghi nhận đơn nợ
        if (debtRemaining > 0) {
            if (customerId == null || customerId <= 1) {
                throw new IllegalArgumentException("Không thể bán nợ cho Khách mua lẻ vãng lai! Vui lòng chọn Khách hàng / Thợ thầu cụ thể.");
            }

            Map<String, Object> custRow;
            try {
                custRow = jdbcTemplate.queryForMap(
                    "SELECT name, credit_limit, is_credit_blocked, debt_term_days FROM customers WHERE id = ?", customerId);
            } catch (Exception ex) {
                throw new IllegalArgumentException("Không tìm thấy thông tin khách hàng ID " + customerId);
            }

            Boolean isBlocked = (Boolean) custRow.get("is_credit_blocked");
            if (Boolean.TRUE.equals(isBlocked)) {
                throw new IllegalStateException("Khách hàng '" + custRow.get("name") + "' đang bị khóa tín dụng do quá hạn thanh toán. Không thể bán nợ thêm!");
            }

            BigDecimal creditLimit = custRow.get("credit_limit") instanceof BigDecimal ? (BigDecimal) custRow.get("credit_limit") : BigDecimal.valueOf(50000000);
            Double currentDebt = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(remaining_amount), 0) FROM partner_debts WHERE customer_id = ? AND status = 'ACTIVE'",
                Double.class, customerId);
            if (currentDebt == null) currentDebt = 0.0;
            double projectedDebt = currentDebt + debtRemaining;
            if (!isOwner && projectedDebt > creditLimit.doubleValue()) {
                throw new IllegalStateException("Khách hàng vượt quá hạn mức công nợ cho phép (" +
                    String.format("%,.0f đ", creditLimit.doubleValue()) + ")! Nợ hiện tại: " + 
                    String.format("%,.0f đ", currentDebt) + ", Đơn nợ mới: " + String.format("%,.0f đ", debtRemaining) +
                    ". Cần Chủ cửa hàng (Owner) phê duyệt!");
            }
        }

        // 3. Lưu đơn hàng vào sale_orders (kèm project_id nếu có)
        Long orderId = jdbcTemplate.queryForObject("""
            INSERT INTO sale_orders (
                order_code, customer_id, project_id, user_id, total_amount, discount_amount,
                final_amount, paid_amount, status, notes, customer_name, created_at, updated_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'DELIVERED', ?, ?, NOW(), NOW())
            RETURNING id
        """, Long.class, orderCode, customerId, projectId, currentUserId != null ? currentUserId : 1,
                totalAmount, discount, finalAmount, paidAmount, notes, customerName);

        // 4. Lưu từng dòng vào order_detail
        for (Map<String, Object> line : processedLines) {
            int pId = ((Number) line.get("productId")).intValue();
            double q = ((Number) line.get("quantity")).doubleValue();
            double p = ((Number) line.get("unitPrice")).doubleValue();
            double lt = ((Number) line.get("lineTotal")).doubleValue();

            jdbcTemplate.update("""
                INSERT INTO order_detail (order_id, product_id, quantity, price_at_time, line_total, dispatched_qty)
                VALUES (?, ?, ?, ?, ?, ?)
            """, orderId, pId, q, p, lt, q);
        }

        // 5. Ghi nhận công nợ vào partner_debts nếu bán chịu / nợ (BR-05 / F-09)
        String actualPaymentStatus = debtRemaining <= 0 ? "PAID" : (paidAmount > 0 ? "PARTIAL" : "UNPAID");
        try {
            jdbcTemplate.update("UPDATE sale_orders SET payment_status = ? WHERE id = ?", actualPaymentStatus, orderId);
        } catch (Exception ignored) {}

        if (debtRemaining > 0 && customerId != null && customerId > 1) {
            int debtTermDays = 30;
            BigDecimal creditLimit = BigDecimal.valueOf(50000000);
            try {
                Map<String, Object> cInfo = jdbcTemplate.queryForMap(
                    "SELECT debt_term_days, credit_limit FROM customers WHERE id = ?", customerId);
                if (cInfo.get("debt_term_days") instanceof Number) {
                    debtTermDays = ((Number) cInfo.get("debt_term_days")).intValue();
                }
                if (cInfo.get("credit_limit") instanceof BigDecimal) {
                    creditLimit = (BigDecimal) cInfo.get("credit_limit");
                }
            } catch (Exception ignored) {}

            LocalDate dueDate = LocalDate.now().plusDays(debtTermDays);
            try {
                jdbcTemplate.update("""
                    INSERT INTO partner_debts (
                        partner_type, customer_id, project_id, order_id, total_amount, paid_amount,
                        remaining_amount, credit_limit, due_date, status, notes, created_at, updated_at
                    )
                    VALUES ('CONTRACTOR', ?, ?, ?, ?, ?, ?, ?, ?::date, 'ACTIVE', ?, NOW(), NOW())
                """, customerId, projectId, orderId, finalAmount, paidAmount, debtRemaining, creditLimit, dueDate.toString(), "Ghi nợ đơn hàng " + orderCode);

                if (projectId != null) {
                    jdbcTemplate.update("UPDATE customer_projects SET current_debt = COALESCE(current_debt, 0) + ? WHERE id = ?", debtRemaining, projectId);
                }
            } catch (Exception ex) {
                log.warn("Không thể ghi nhận công nợ vào partner_debts: {}", ex.getMessage());
            }
        }

        // 6. Ghi nhận quỹ tiền mặt & sổ tài chính nếu có thanh toán tiền mặt (BR-06)
        if (paidAmount > 0) {
            try {
                jdbcTemplate.update("UPDATE cash_funds SET balance = balance + ?, updated_at = NOW() WHERE is_default = true", paidAmount);
                jdbcTemplate.update("""
                    INSERT INTO finance_ledger (
                        ledger_code, transaction_date, transaction_type, reference_type, reference_id, amount, description, created_by, created_at, updated_at
                    ) VALUES (?, CURRENT_DATE, 'INCOME', 'ORDER', ?, ?, ?, ?, NOW(), NOW())
                """, "THU-" + orderCode, orderId, paidAmount, "Thu tiền đơn hàng bán lẻ " + orderCode, currentUserId != null ? currentUserId : 1);
            } catch (Exception ex) {
                log.warn("Lỗi ghi nhận sổ tài chính / finance_ledger cho đơn hàng {}: {}", orderCode, ex.getMessage());
            }
        }

        // 7. Trả về kết quả
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("id", orderId);
        detail.put("orderCode", orderCode);
        detail.put("customerId", customerId != null ? customerId : 0);
        detail.put("customerName", customerName);
        detail.put("projectId", projectId);
        detail.put("totalAmount", totalAmount);
        detail.put("discountAmount", discount);
        detail.put("finalAmount", finalAmount);
        detail.put("paidAmount", paidAmount);
        detail.put("remainingAmount", debtRemaining);
        detail.put("status", "Delivered");
        detail.put("orderChannel", "Retail");
        detail.put("paymentStatus", debtRemaining > 0 ? "Debt" : "Paid");
        detail.put("itemsCount", processedLines.size());
        detail.put("lines", processedLines);
        detail.put("items", processedLines);
        detail.put("createdAt", LocalDateTime.now().toString());
        detail.put("updatedAt", LocalDateTime.now().toString());

        return detail;
    }
}
