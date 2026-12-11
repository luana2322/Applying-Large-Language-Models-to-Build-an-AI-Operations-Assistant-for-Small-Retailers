package com.retail.assistant.domain.service.finance;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class CashShiftService {

    private static final Logger log = LoggerFactory.getLogger(CashShiftService.class);

    private final JdbcTemplate jdbcTemplate;

    public CashShiftService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Lấy thông tin ca làm việc hiện tại đang mở của nhân viên/quỹ tiền
     */
    public Map<String, Object> getCurrentShift(Long userId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
            SELECT id, fund_id, business_date, initial_cash, expected_cash, counted_cash,
                   variance, notes, status, opened_by, closed_by, created_at, closed_at
            FROM daily_cash_closings
            WHERE status = 'Open'
            ORDER BY id DESC LIMIT 1
        """);

        if (rows.isEmpty()) {
            return Map.of("hasOpenShift", false);
        }

        Map<String, Object> shift = new LinkedHashMap<>(rows.get(0));
        long shiftId = ((Number) shift.get("id")).longValue();
        Object createdAtObj = shift.get("created_at");
        double initialCash = shift.get("initial_cash") instanceof Number ? ((Number) shift.get("initial_cash")).doubleValue() : 0.0;

        // Tính doanh thu bán lẻ tiền mặt phát sinh trong ca
        Double cashSales = jdbcTemplate.queryForObject("""
            SELECT COALESCE(SUM(paid_amount), 0)
            FROM sale_orders
            WHERE status != 'CANCELLED' AND created_at >= ?
        """, Double.class, createdAtObj);

        // Tính tiền thu nợ tiền mặt phát sinh trong ca
        Double debtCollected = jdbcTemplate.queryForObject("""
            SELECT COALESCE(SUM(dp.amount), 0)
            FROM debt_payments dp
            LEFT JOIN cash_funds cf ON dp.fund_id = cf.id
            WHERE (cf.fund_type = 'CASH' OR dp.fund_id IS NULL) AND dp.created_at >= ?
        """, Double.class, createdAtObj);

        // Tính tiền hoàn trả hàng tiền mặt phát sinh trong ca
        Double refundCash = jdbcTemplate.queryForObject("""
            SELECT COALESCE(SUM(total_refund_amount), 0)
            FROM sale_returns
            WHERE refund_method = 'CASH' AND created_at >= ?
        """, Double.class, createdAtObj);

        double totalCashSales = cashSales != null ? cashSales : 0.0;
        double totalDebtCollected = debtCollected != null ? debtCollected : 0.0;
        double totalRefund = refundCash != null ? refundCash : 0.0;

        double expectedCash = initialCash + totalCashSales + totalDebtCollected - totalRefund;

        shift.put("hasOpenShift", true);
        shift.put("totalCashSales", totalCashSales);
        shift.put("totalDebtCollected", totalDebtCollected);
        shift.put("totalRefundCash", totalRefund);
        shift.put("calculatedExpectedCash", expectedCash);

        return shift;
    }

    /**
     * Mở ca làm việc mới (Spec Pack F-03)
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> openShift(Long userId, Map<String, Object> body) {
        // Kiểm tra ca đang mở
        List<Map<String, Object>> existing = jdbcTemplate.queryForList(
            "SELECT id FROM daily_cash_closings WHERE status = 'Open' LIMIT 1"
        );
        if (!existing.isEmpty()) {
            long existingId = ((Number) existing.get(0).get("id")).longValue();
            return Map.of(
                "success", true,
                "message", "Hiện đang có một ca làm việc đang mở (ID: " + existingId + ")",
                "shiftId", existingId
            );
        }

        double initialCash = 0.0;
        if (body.get("initialCash") instanceof Number) {
            initialCash = ((Number) body.get("initialCash")).doubleValue();
        }

        String notes = body.containsKey("notes") && body.get("notes") != null
                ? body.get("notes").toString() : "Mở ca thu ngân POS";

        // Lấy quỹ tiền mặt mặc định
        Integer fundId = jdbcTemplate.queryForObject(
            "SELECT id FROM cash_funds WHERE is_default = true LIMIT 1", Integer.class);
        if (fundId == null) {
            fundId = 1;
        }

        Long shiftId = jdbcTemplate.queryForObject("""
            INSERT INTO daily_cash_closings (
                fund_id, business_date, initial_cash, expected_cash, status,
                opened_by, notes, created_at, updated_at
            )
            VALUES (?, CURRENT_DATE, ?, ?, 'Open', ?, ?, NOW(), NOW())
            RETURNING id
        """, Long.class, fundId, initialCash, initialCash, userId != null ? userId : 1, notes);

        return Map.of(
            "success", true,
            "shiftId", shiftId,
            "initialCash", initialCash,
            "status", "Open",
            "message", "Mở ca làm việc thành công"
        );
    }

    /**
     * Đóng ca & chốt sổ tiền mặt thực tế (Spec Pack F-03)
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> closeShift(Long shiftId, Long userId, Map<String, Object> body) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
            "SELECT id, initial_cash, created_at, status FROM daily_cash_closings WHERE id = ?", shiftId);

        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy ca làm việc ID " + shiftId);
        }

        Map<String, Object> shift = rows.get(0);
        if ("Closed".equalsIgnoreCase((String) shift.get("status"))) {
            throw new IllegalStateException("Ca làm việc này đã được đóng trước đó");
        }

        Object createdAtObj = shift.get("created_at");
        double initialCash = shift.get("initial_cash") instanceof Number ? ((Number) shift.get("initial_cash")).doubleValue() : 0.0;

        Double cashSales = jdbcTemplate.queryForObject("""
            SELECT COALESCE(SUM(paid_amount), 0)
            FROM sale_orders
            WHERE status != 'CANCELLED' AND created_at >= ?
        """, Double.class, createdAtObj);

        Double debtCollected = jdbcTemplate.queryForObject("""
            SELECT COALESCE(SUM(dp.amount), 0)
            FROM debt_payments dp
            LEFT JOIN cash_funds cf ON dp.fund_id = cf.id
            WHERE (cf.fund_type = 'CASH' OR dp.fund_id IS NULL) AND dp.created_at >= ?
        """, Double.class, createdAtObj);

        Double refundCash = jdbcTemplate.queryForObject("""
            SELECT COALESCE(SUM(total_refund_amount), 0)
            FROM sale_returns
            WHERE refund_method = 'CASH' AND created_at >= ?
        """, Double.class, createdAtObj);

        double totalCashSales = cashSales != null ? cashSales : 0.0;
        double totalDebtCollected = debtCollected != null ? debtCollected : 0.0;
        double totalRefund = refundCash != null ? refundCash : 0.0;
        double expectedCash = initialCash + totalCashSales + totalDebtCollected - totalRefund;

        double countedCash = expectedCash;
        if (body.get("countedCash") instanceof Number) {
            countedCash = ((Number) body.get("countedCash")).doubleValue();
        }

        double variance = countedCash - expectedCash;
        String notes = body.containsKey("notes") && body.get("notes") != null
                ? body.get("notes").toString() : "Chốt ca cuối ngày";

        jdbcTemplate.update("""
            UPDATE daily_cash_closings
            SET status = 'Closed', expected_cash = ?, counted_cash = ?, variance = ?,
                notes = ?, closed_by = ?, closed_at = NOW(), updated_at = NOW()
            WHERE id = ?
        """, expectedCash, countedCash, variance, notes, userId != null ? userId : 1, shiftId);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("shiftId", shiftId);
        result.put("initialCash", initialCash);
        result.put("totalCashSales", totalCashSales);
        result.put("totalDebtCollected", totalDebtCollected);
        result.put("totalRefundCash", totalRefund);
        result.put("expectedCash", expectedCash);
        result.put("countedCash", countedCash);
        result.put("variance", variance);
        result.put("status", "Closed");
        result.put("closedAt", LocalDateTime.now().toString());
        result.put("message", variance == 0 ? "Chốt ca khớp số tiền hoàn hảo!" : 
            (variance > 0 ? "Chốt ca thừa tiền: +" + String.format("%,.0f đ", variance) : 
             "Chốt ca thiếu tiền: " + String.format("%,.0f đ", variance)));

        return result;
    }

    /**
     * Lịch sử các ca làm việc (Spec Pack F-03, F-04: Staff chỉ xem ca của mình, Owner xem tất cả)
     */
    public List<Map<String, Object>> getShiftHistory(Long userId, String userRole) {
        String normRole = (userRole != null ? userRole : "STAFF").toUpperCase().replace("ROLE_", "");
        boolean isOwner = normRole.contains("OWNER") || normRole.contains("ADMIN");

        String sql = """
            SELECT d.id, d.business_date, d.initial_cash, d.expected_cash, d.counted_cash,
                   d.variance, d.status, d.notes, d.created_at, d.closed_at,
                   u1.full_name as opened_by_name, u2.full_name as closed_by_name
            FROM daily_cash_closings d
            LEFT JOIN users u1 ON d.opened_by = u1.id
            LEFT JOIN users u2 ON d.closed_by = u2.id
        """;

        if (!isOwner && userId != null) {
            sql += " WHERE d.opened_by = " + userId;
        }

        sql += " ORDER BY d.id DESC LIMIT 30";

        return jdbcTemplate.queryForList(sql);
    }
}
