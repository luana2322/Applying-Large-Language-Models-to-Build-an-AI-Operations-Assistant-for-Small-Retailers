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
public class SaleReturnService {

    private static final Logger log = LoggerFactory.getLogger(SaleReturnService.class);

    private final JdbcTemplate jdbcTemplate;

    public SaleReturnService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> processReturn(Long orderId, Map<String, Object> body, Long currentUserId, String userRole) {
        if (orderId == null) {
            throw new IllegalArgumentException("Mã đơn hàng không hợp lệ");
        }

        String normRole = (userRole != null ? userRole : "STAFF").toUpperCase().replace("ROLE_", "");
        boolean isOwner = normRole.contains("OWNER") || normRole.contains("ADMIN");

        // 1. Kiểm tra đơn hàng gốc
        List<Map<String, Object>> orderRows = jdbcTemplate.queryForList("""
            SELECT id, order_code, customer_id, customer_name, total_amount, paid_amount,
                   final_amount, status, project_id, created_at
            FROM sale_orders WHERE id = ?
        """, orderId);

        if (orderRows.isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy đơn hàng ID " + orderId);
        }

        Map<String, Object> order = orderRows.get(0);
        String orderCode = (String) order.get("order_code");
        String orderStatus = (String) order.get("status");
        if ("CANCELLED".equalsIgnoreCase(orderStatus)) {
            throw new IllegalStateException("Đơn hàng đã bị hủy, không thể lập phiếu trả hàng!");
        }

        Integer customerId = order.get("customer_id") instanceof Number ? ((Number) order.get("customer_id")).intValue() : null;
        Long projectId = order.get("project_id") instanceof Number ? ((Number) order.get("project_id")).longValue() : null;

        List<?> rawItems = body.get("items") instanceof List ? (List<?>) body.get("items") : Collections.emptyList();
        if (rawItems.isEmpty()) {
            throw new IllegalArgumentException("Phiếu trả hàng phải có ít nhất 1 sản phẩm");
        }

        String reason = body.containsKey("reason") && body.get("reason") != null
                ? body.get("reason").toString() : "Khách hàng đổi trả sản phẩm";
        String refundMethod = body.containsKey("refundMethod") && body.get("refundMethod") != null
                ? body.get("refundMethod").toString().toUpperCase() : "CASH";

        // Sinh mã phiếu trả: TH-yymmdd-xxxx
        String datePrefix = LocalDate.now().format(DateTimeFormatter.ofPattern("yyMMdd"));
        String randomSuffix = String.format("%04d", (System.currentTimeMillis() % 10000));
        String returnCode = "TH-" + datePrefix + "-" + randomSuffix;

        double totalRefundAmount = 0.0;
        List<Map<String, Object>> processedReturnLines = new ArrayList<>();

        // 2. Duyệt từng sản phẩm hoàn trả, kiểm tra số lượng và giá tại thời điểm mua
        for (Object item : rawItems) {
            if (!(item instanceof Map)) continue;
            Map<?, ?> lineMap = (Map<?, ?>) item;

            if (!(lineMap.get("productId") instanceof Number)) {
                throw new IllegalArgumentException("Dòng sản phẩm trả thiếu productId");
            }
            int productId = ((Number) lineMap.get("productId")).intValue();
            double returnQty = lineMap.get("quantity") instanceof Number
                    ? ((Number) lineMap.get("quantity")).doubleValue() : 1.0;

            if (returnQty <= 0) {
                throw new IllegalArgumentException("Số lượng trả lại của sản phẩm ID " + productId + " phải lớn hơn 0");
            }

            // Tra cứu dòng đơn hàng gốc
            List<Map<String, Object>> detailRows = jdbcTemplate.queryForList("""
                SELECT od.quantity, od.price_at_time, p.name as product_name, p.sku_code
                FROM order_detail od
                JOIN products p ON od.product_id = p.id
                WHERE od.order_id = ? AND od.product_id = ?
            """, orderId, productId);

            if (detailRows.isEmpty()) {
                throw new IllegalArgumentException("Sản phẩm ID " + productId + " không tồn tại trong đơn hàng gốc " + orderCode);
            }

            Map<String, Object> detail = detailRows.get(0);
            double originalQty = ((Number) detail.get("quantity")).doubleValue();
            double priceAtTime = ((Number) detail.get("price_at_time")).doubleValue();
            String pName = (String) detail.get("product_name");
            String sku = (String) detail.get("sku_code");

            // Kiểm tra số lượng đã trả trước đó
            Double previouslyReturned = jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(srd.quantity), 0)
                FROM sale_return_details srd
                JOIN sale_returns sr ON srd.return_id = sr.id
                WHERE sr.order_id = ? AND srd.product_id = ?
            """, Double.class, orderId, productId);

            double alreadyReturned = previouslyReturned != null ? previouslyReturned : 0.0;
            if (alreadyReturned + returnQty > originalQty + 0.0001) {
                throw new IllegalArgumentException("Số lượng trả (" + returnQty + ") vượt quá số lượng còn lại có thể trả của sản phẩm '" +
                        pName + "' (Đã mua: " + originalQty + ", Đã trả trước đó: " + alreadyReturned + ")");
            }

            double lineRefund = priceAtTime * returnQty;
            totalRefundAmount += lineRefund;

            boolean restock = !Boolean.FALSE.equals(lineMap.get("restock"));
            if (restock) {
                // Hoàn lại kho cho lô hàng
                jdbcTemplate.update("""
                    UPDATE inventory 
                    SET quantity = quantity + ?, updated_at = NOW() 
                    WHERE id = (
                        SELECT id FROM inventory 
                        WHERE product_id = ? 
                        ORDER BY id ASC 
                        LIMIT 1
                    )
                """, returnQty, productId);

                // Ghi nhật ký kho inventory_log (dùng action_type chuẩn 'RETURN')
                jdbcTemplate.update("""
                    INSERT INTO inventory_log (product_id, action_type, quantity_change, user_id, reference_note, created_at)
                    VALUES (?, 'RETURN', ?, ?, ?, NOW())
                """, productId, returnQty, currentUserId != null ? currentUserId : 1, "Trả hàng đơn " + orderCode + " (Phiếu: " + returnCode + ")");
            }

            Map<String, Object> processed = new LinkedHashMap<>();
            processed.put("productId", productId);
            processed.put("productName", pName);
            processed.put("skuCode", sku);
            processed.put("quantity", returnQty);
            processed.put("unitPrice", priceAtTime);
            processed.put("lineTotal", lineRefund);
            processed.put("restock", restock);
            processedReturnLines.add(processed);
        }

        // 3. Lưu phiếu trả hàng sale_returns
        Long returnId = jdbcTemplate.queryForObject("""
            INSERT INTO sale_returns (
                return_code, order_id, customer_id, user_id, total_refund_amount,
                refund_method, status, approved_by, approved_at, reason, created_at, updated_at
            )
            VALUES (?, ?, ?, ?, ?, ?, 'COMPLETED', ?, NOW(), ?, NOW(), NOW())
            RETURNING id
        """, Long.class, returnCode, orderId, customerId, currentUserId != null ? currentUserId : 1,
                totalRefundAmount, refundMethod, isOwner ? currentUserId : null, reason);

        // 4. Lưu chi tiết phiếu trả sale_return_details
        for (Map<String, Object> rLine : processedReturnLines) {
            int pId = ((Number) rLine.get("productId")).intValue();
            double q = ((Number) rLine.get("quantity")).doubleValue();
            double p = ((Number) rLine.get("unitPrice")).doubleValue();
            double lt = ((Number) rLine.get("lineTotal")).doubleValue();
            boolean rk = Boolean.TRUE.equals(rLine.get("restock"));

            jdbcTemplate.update("""
                INSERT INTO sale_return_details (return_id, product_id, quantity, unit_price, line_total, restock, created_at)
                VALUES (?, ?, ?, ?, ?, ?, NOW())
            """, returnId, pId, q, p, lt, rk);
        }

        // 5. Xử lý hoàn tiền hoặc trừ công nợ (B2, F-10)
        if ("DEDUCT_DEBT".equalsIgnoreCase(refundMethod)) {
            // Cấn trừ nợ trong partner_debts
            try {
                jdbcTemplate.update("""
                    UPDATE partner_debts
                    SET remaining_amount = GREATEST(0, remaining_amount - ?),
                        updated_at = NOW(),
                        notes = COALESCE(notes, '') || ' [Trừ nợ do trả hàng: ' || ? || ']'
                    WHERE order_id = ? AND status = 'ACTIVE'
                """, totalRefundAmount, returnCode, orderId);

                if (projectId != null) {
                    jdbcTemplate.update("""
                        UPDATE customer_projects 
                        SET current_debt = GREATEST(0, COALESCE(current_debt, 0) - ?) 
                        WHERE id = ?
                    """, totalRefundAmount, projectId);
                }
            } catch (Exception ex) {
                log.warn("Lỗi cấn trừ công nợ khi trả hàng: {}", ex.getMessage());
            }
        } else {
            // Hoàn tiền mặt cho khách: trừ quỹ tiền mặt & ghi sổ tài chính
            try {
                jdbcTemplate.update("UPDATE cash_funds SET balance = balance - ?, updated_at = NOW() WHERE is_default = true", totalRefundAmount);
                jdbcTemplate.update("""
                    INSERT INTO finance_ledger (
                        ledger_code, transaction_date, transaction_type, reference_type, reference_id, amount, description, created_by, created_at, updated_at
                    ) VALUES (?, CURRENT_DATE, 'EXPENSE', 'ORDER', ?, ?, ?, ?, NOW(), NOW())
                """, "HOAN-" + returnCode, orderId, totalRefundAmount, "Chi tiền hoàn trả hàng theo phiếu " + returnCode + " (Đơn gốc: " + orderCode + ")", currentUserId != null ? currentUserId : 1);
            } catch (Exception ex) {
                log.warn("Lỗi ghi nhận sổ quỹ / finance_ledger khi trả hàng: {}", ex.getMessage());
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", returnId);
        result.put("returnCode", returnCode);
        result.put("orderId", orderId);
        result.put("orderCode", orderCode);
        result.put("totalRefundAmount", totalRefundAmount);
        result.put("refundMethod", refundMethod);
        result.put("status", "COMPLETED");
        result.put("reason", reason);
        result.put("items", processedReturnLines);
        result.put("createdAt", LocalDateTime.now().toString());

        return result;
    }
}
