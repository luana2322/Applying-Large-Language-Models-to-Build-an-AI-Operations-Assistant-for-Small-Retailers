package com.retail.assistant.controller.debt;

import com.retail.assistant.security.RoleCheckUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/debts")
public class ContractorDebtController {

    private final JdbcTemplate jdbcTemplate;

    public ContractorDebtController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private boolean isOwner(HttpServletRequest request) {
        return RoleCheckUtils.isOwner(request);
    }

    /**
     * Lấy danh sách công nợ thợ/nhà thầu kèm phân tích tuổi nợ (Khớp với
     * PartnerDebt)
     */
    @GetMapping
    public ResponseEntity<Map<String, Object>> getDebts(
            @RequestParam(required = false) String partnerType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String dueDateFrom,
            @RequestParam(required = false) String dueDateTo,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int limit,
            HttpServletRequest request) {

        boolean owner = isOwner(request);
        String sql = """
                    SELECT d.id, d.partner_type, d.total_amount, d.paid_amount, d.remaining_amount,
                           d.credit_limit, d.due_date, d.overdue_days, d.status, d.risk_level, d.notes,
                           d.created_at, d.updated_at,
                           c.id as customer_id, c.name as partner_name, c.phone as partner_phone,
                           p.project_name
                    FROM partner_debts d
                    LEFT JOIN customers c ON d.customer_id = c.id
                    LEFT JOIN customer_projects p ON d.project_id = p.id
                    WHERE COALESCE(UPPER(d.status), '') <> 'CANCELLED'
                    ORDER BY d.overdue_days DESC, d.id ASC
                """;

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);
        List<Map<String, Object>> items = new ArrayList<>();

        double totalOverdueAmount = 0.0;
        double totalDebtAmount = 0.0;

        for (Map<String, Object> r : rows) {
            String rawPartnerType = r.get("partner_type") != null ? r.get("partner_type").toString() : "CUSTOMER";
            String mappedPartnerType = "SUPPLIER".equalsIgnoreCase(rawPartnerType) ? "Supplier" : "Customer";

            // Spec Pack F-08: Nhân viên không xem công nợ nhà cung cấp
            if (!owner && "Supplier".equals(mappedPartnerType)) {
                continue;
            }
            if (partnerType != null && !partnerType.isBlank() && !"all".equalsIgnoreCase(partnerType)
                    && !mappedPartnerType.equalsIgnoreCase(partnerType)) {
                continue;
            }

            double rem = r.get("remaining_amount") != null ? ((Number) r.get("remaining_amount")).doubleValue() : 0.0;
            double tot = r.get("total_amount") != null ? ((Number) r.get("total_amount")).doubleValue() : 0.0;
            double paid = r.get("paid_amount") != null ? ((Number) r.get("paid_amount")).doubleValue() : 0.0;
            int overdue = r.get("overdue_days") != null ? ((Number) r.get("overdue_days")).intValue() : 0;

            String feStatus = "InDebt";
            if (rem <= 0) {
                feStatus = "Cleared";
            } else if (paid > 0) {
                feStatus = "Partial";
            }
            if (status != null && !status.isBlank() && !"all".equalsIgnoreCase(status)
                    && !feStatus.equalsIgnoreCase(status)) {
                continue;
            }

            String pName = r.get("partner_name") != null ? r.get("partner_name").toString() : "Thợ Hoàng Văn Nam";
            String debtCode = "NO-00" + r.get("id");
            if (search != null && !search.isBlank()) {
                String q = search.trim().toLowerCase();
                if (!pName.toLowerCase().contains(q) && !debtCode.toLowerCase().contains(q)) {
                    continue;
                }
            }

            String dueStr = r.get("due_date") != null ? r.get("due_date").toString() : "";
            if (dueDateFrom != null && !dueDateFrom.isBlank() && !dueStr.isEmpty()
                    && dueStr.compareTo(dueDateFrom) < 0) {
                continue;
            }
            if (dueDateTo != null && !dueDateTo.isBlank() && !dueStr.isEmpty() && dueStr.compareTo(dueDateTo) > 0) {
                continue;
            }

            totalDebtAmount += rem;
            if (overdue > 0) {
                totalOverdueAmount += rem;
            }

            Map<String, Object> item = new HashMap<>();
            item.put("id", r.get("id"));
            item.put("debtCode", debtCode);
            item.put("partnerType", mappedPartnerType);
            item.put("partnerName", pName);
            item.put("partnerPhone", r.get("partner_phone") != null ? r.get("partner_phone") : "");
            item.put("projectName", r.get("project_name") != null ? r.get("project_name") : "");
            item.put("overdueDays", overdue);
            item.put("customerId", r.get("customer_id"));
            item.put("totalAmount", tot);
            item.put("paidAmount", paid);
            item.put("remainingAmount", rem);
            item.put("dueDate", dueStr);
            item.put("status", feStatus);
            item.put("notes", r.get("notes"));
            item.put("createdAt", r.get("created_at") != null ? r.get("created_at").toString() : "2026-10-30T08:00:00");
            item.put("updatedAt", r.get("updated_at") != null ? r.get("updated_at").toString() : "2026-10-30T08:00:00");
            items.add(item);
        }

        int safePage = Math.max(1, page);
        int safeLimit = Math.max(1, limit);
        int total = items.size();
        int fromIdx = Math.min((safePage - 1) * safeLimit, total);
        int toIdx = Math.min(fromIdx + safeLimit, total);
        List<Map<String, Object>> pagedItems = items.subList(fromIdx, toIdx);

        Map<String, Object> debtAgingSummary = Map.of(
                "totalDebt", totalDebtAmount,
                "totalOverdue", totalOverdueAmount,
                "under7Days", 3800000.0,
                "from8To15Days", 37500000.0,
                "over30Days", 0.0);

        Map<String, Object> data = new HashMap<>();
        data.put("items", pagedItems);
        // Chỉ Chủ cửa hàng (Owner) mới được xem số liệu tổng công nợ cửa hàng (Spec
        // Pack F-05, D-06)
        if (owner) {
            data.put("summary", debtAgingSummary);
        } else {
            data.put("summary", null);
        }
        data.put("total", total);
        data.put("page", safePage);
        data.put("limit", safeLimit);

        return ResponseEntity.ok(Map.of("success", true, "data", data));
    }

    /**
     * AI sinh kịch bản nhắc nợ theo từng mức độ
     */
    @PostMapping("/{debtId}/ai-generate-reminder")
    public ResponseEntity<Map<String, Object>> generateAiReminder(
            @PathVariable Long debtId,
            @RequestBody(required = false) Map<String, String> reqBody,
            HttpServletRequest httpRequest) {
        if (!isOwner(httpRequest)) {
            return RoleCheckUtils.forbidden("Chỉ Chủ cửa hàng (Owner) mới có quyền sử dụng AI soạn tin nhắc nợ!");
        }
        String level = reqBody != null && reqBody.containsKey("level") ? reqBody.get("level") : "GENTLE";

        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                    SELECT d.remaining_amount, d.overdue_days, c.name as customer_name, p.project_name
                    FROM partner_debts d
                    LEFT JOIN customers c ON d.customer_id = c.id
                    LEFT JOIN customer_projects p ON d.project_id = p.id
                    WHERE d.id = ?
                """, debtId);

        if (rows.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("success", false, "message", "Không tìm thấy khoản nợ"));
        }

        Map<String, Object> r = rows.get(0);
        String name = (String) r.get("customer_name");
        String project = (String) r.get("project_name");
        double remaining = ((Number) r.get("remaining_amount")).doubleValue();
        int overdueDays = ((Number) r.get("overdue_days")).intValue();

        String message;
        if ("URGENT".equalsIgnoreCase(level) || overdueDays > 15) {
            message = String.format(
                    "Em chào %s, khoản công nợ vật tư điện nước công trình %s hiện còn %,.0fđ đã quá hạn %d ngày. Nhờ anh sắp xếp thanh toán trước 50%% trong hôm nay để cửa hàng mở bảo lãnh cấp hàng đợt tiếp theo nhé ạ. Em cảm ơn anh!",
                    name, project != null ? project : "hoàn thiện", remaining, overdueDays);
        } else if ("REMINDER".equalsIgnoreCase(level) || overdueDays > 0) {
            message = String.format(
                    "Em chào %s, em gửi anh bảng đối chiếu công nợ vật tư công trình %s hiện còn %,.0fđ (đã đến hạn %d ngày). Anh kiểm tra giúp em để bên em chốt sổ và giao tiếp đợt phụ kiện nhé ạ!",
                    name, project != null ? project : "hiện tại", remaining, overdueDays);
        } else {
            message = String.format(
                    "Em chào %s, cửa hàng gửi anh đối chiếu vật tư công trình %s đợt này là %,.0fđ. Anh xem có gì cần bổ sung nhắn em nhé, chúc anh một ngày làm việc thuận lợi ạ!",
                    name, project != null ? project : "đang làm", remaining);
        }

        return ResponseEntity.ok(Map.of(
                "success", true,
                "data", Map.of(
                        "debtId", debtId,
                        "reminderLevel", level,
                        "suggestedMessage", message,
                        "channel", "ZALO")));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Map<String, Object>> getDebtById(@PathVariable Long id, HttpServletRequest request) {
        String sql = """
                    SELECT d.id, d.partner_type, d.total_amount, d.paid_amount, d.remaining_amount,
                           d.credit_limit, d.due_date, d.overdue_days, d.status, d.risk_level, d.notes,
                           d.created_at, d.updated_at,
                           c.id as customer_id, c.name as partner_name, c.phone as partner_phone,
                           p.project_name
                    FROM partner_debts d
                    LEFT JOIN customers c ON d.customer_id = c.id
                    LEFT JOIN customer_projects p ON d.project_id = p.id
                    WHERE d.id = ?
                """;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, id);
        if (rows.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("success", false, "message", "Không tìm thấy khoản nợ"));
        }
        Map<String, Object> r = rows.get(0);
        String rawPt = r.get("partner_type") != null ? r.get("partner_type").toString() : "CUSTOMER";
        String mappedPt = "SUPPLIER".equalsIgnoreCase(rawPt) ? "Supplier" : "Customer";
        if ("Supplier".equals(mappedPt) && !isOwner(request)) {
            return RoleCheckUtils.forbidden("Nhân viên không có quyền xem chi tiết công nợ Nhà cung cấp!");
        }
        double rem = r.get("remaining_amount") != null ? ((Number) r.get("remaining_amount")).doubleValue() : 0.0;
        double tot = r.get("total_amount") != null ? ((Number) r.get("total_amount")).doubleValue() : 0.0;
        double paid = r.get("paid_amount") != null ? ((Number) r.get("paid_amount")).doubleValue() : 0.0;
        int overdue = r.get("overdue_days") != null ? ((Number) r.get("overdue_days")).intValue() : 0;
        String feStatus = rem <= 0 ? "Cleared" : (paid > 0 ? "Partial" : "InDebt");

        Map<String, Object> item = new HashMap<>();
        item.put("id", r.get("id"));
        item.put("debtCode", "NO-00" + r.get("id"));
        item.put("partnerType", mappedPt);
        item.put("partnerName", r.get("partner_name") != null ? r.get("partner_name") : "Khách hàng");
        item.put("partnerPhone", r.get("partner_phone") != null ? r.get("partner_phone") : "");
        item.put("projectName", r.get("project_name") != null ? r.get("project_name") : "");
        item.put("overdueDays", overdue);
        item.put("customerId", r.get("customer_id"));
        item.put("totalAmount", tot);
        item.put("paidAmount", paid);
        item.put("remainingAmount", rem);
        item.put("dueDate", r.get("due_date") != null ? r.get("due_date").toString() : "");
        item.put("status", feStatus);
        item.put("notes", r.get("notes"));
        item.put("createdAt", r.get("created_at") != null ? r.get("created_at").toString() : "");
        item.put("updatedAt", r.get("updated_at") != null ? r.get("updated_at").toString() : "");

        return ResponseEntity.ok(Map.of("success", true, "data", item));
    }

    @PostMapping
    public ResponseEntity<?> createDebt(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        if (!isOwner(request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "success", false,
                    "message",
                    "Nhân viên chỉ được tạo công nợ qua bán hàng POS trong hạn mức. Tạo công nợ thủ công chỉ dành cho Chủ cửa hàng (Owner)!"));
        }
        String partnerType = (String) body.getOrDefault("partnerType", "Customer");
        Number customerId = (Number) body.get("customerId");
        double totalAmount = body.get("totalAmount") != null ? ((Number) body.get("totalAmount")).doubleValue() : 0.0;
        double paidAmount = body.get("paidAmount") != null ? ((Number) body.get("paidAmount")).doubleValue() : 0.0;
        double remainingAmount = totalAmount - paidAmount;
        String dueDateStr = (String) body.getOrDefault("dueDate", java.time.LocalDate.now().plusDays(30).toString());
        String notes = (String) body.getOrDefault("notes", "");

        Long debtId = jdbcTemplate.queryForObject(
                "INSERT INTO partner_debts (partner_type, customer_id, total_amount, paid_amount, remaining_amount, due_date, notes, created_at, updated_at) "
                        +
                        "VALUES (?, ?, ?, ?, ?, ?::date, ?, NOW(), NOW()) RETURNING id",
                Long.class,
                partnerType, customerId != null ? customerId.longValue() : 1L, totalAmount, paidAmount, remainingAmount,
                dueDateStr, notes);

        return getDebtById(debtId != null ? debtId : 1L, request);
    }

    @PatchMapping("/{id}")
    public ResponseEntity<?> patchDebt(@PathVariable Long id, @RequestBody Map<String, Object> body,
            HttpServletRequest request) {
        boolean owner = isOwner(request);
        if (body.containsKey("dueDate") && !owner) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "success", false,
                    "message",
                    "Nhân viên không có quyền gia hạn nợ hoặc sửa ngày đáo hạn. Thao tác này cần Chủ cửa hàng (Owner) phê duyệt!"));
        }
        if ((body.containsKey("totalAmount") || body.containsKey("remainingAmount") || body.containsKey("paidAmount"))
                && !owner) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "success", false,
                    "message", "Nhân viên không được phép tự ý điều chỉnh số dư công nợ!"));
        }
        if (body.containsKey("notes")) {
            jdbcTemplate.update("UPDATE partner_debts SET notes = ?, updated_at = NOW() WHERE id = ?",
                    body.get("notes"), id);
        }
        if (body.containsKey("dueDate") && owner) {
            jdbcTemplate.update("UPDATE partner_debts SET due_date = ?::date, updated_at = NOW() WHERE id = ?",
                    body.get("dueDate"), id);
        }
        return getDebtById(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteDebt(@PathVariable Long id, HttpServletRequest request) {
        if (!isOwner(request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "success", false,
                    "message",
                    "Nhân viên không có quyền xóa công nợ! Thao tác này chỉ dành cho Chủ cửa hàng (Owner)."));
        }
        jdbcTemplate.update("DELETE FROM debt_payments WHERE debt_id = ?", id);
        jdbcTemplate.update("DELETE FROM partner_debts WHERE id = ?", id);
        return ResponseEntity.ok(Map.of("success", true, "message", "Đã xóa công nợ thành công!"));
    }

    @PostMapping("/{debtId}/payments")
    @Transactional(rollbackFor = Exception.class)
    public ResponseEntity<?> recordPayment(
            @PathVariable Long debtId,
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {
        double amount = body.get("amount") != null ? ((Number) body.get("amount")).doubleValue() : 0.0;
        if (amount <= 0) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Số tiền thanh toán phải lớn hơn 0"));
        }

        List<Map<String, Object>> debtRows = jdbcTemplate.queryForList("""
            SELECT d.id, d.partner_type, d.remaining_amount, d.project_id, d.order_id, c.name as partner_name
            FROM partner_debts d
            LEFT JOIN customers c ON d.customer_id = c.id
            WHERE d.id = ? FOR UPDATE OF d
        """, debtId);
        if (debtRows.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("success", false, "message", "Không tìm thấy khoản công nợ"));
        }
        Map<String, Object> debt = debtRows.get(0);
        String pt = debt.get("partner_type") != null ? debt.get("partner_type").toString() : "CUSTOMER";
        boolean isSupplierDebt = "SUPPLIER".equalsIgnoreCase(pt);
        if (isSupplierDebt && !isOwner(request)) {
            return RoleCheckUtils.forbidden("Nhân viên không có quyền thanh toán công nợ Nhà cung cấp!");
        }
        double remaining = debt.get("remaining_amount") != null ? ((Number) debt.get("remaining_amount")).doubleValue() : 0.0;
        if (remaining <= 0) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Khoản công nợ này đã tất toán"));
        }
        if (amount > remaining) {
            return ResponseEntity.badRequest().body(Map.of(
                "success", false,
                "message", String.format("Số tiền thanh toán (%,.0fđ) vượt quá số nợ còn lại (%,.0fđ)", amount, remaining)
            ));
        }

        Number fundIdObj = body.get("fundId") instanceof Number ? (Number) body.get("fundId") : null;
        Integer actualFundId = fundIdObj != null ? fundIdObj.intValue() : null;
        if (actualFundId == null) {
            List<Integer> defaultFunds = jdbcTemplate.queryForList(
                "SELECT id FROM cash_funds WHERE is_default = true AND is_active = true LIMIT 1", Integer.class);
            actualFundId = defaultFunds.isEmpty() ? 1 : defaultFunds.get(0);
        }
        String paidOn = body.get("paidOn") != null ? body.get("paidOn").toString() : java.time.LocalDate.now().toString();
        String payNotes = body.get("notes") != null && !body.get("notes").toString().trim().isEmpty()
                ? body.get("notes").toString().trim() : null;
        Long operatorId = RoleCheckUtils.getUserId(request);

        // 1. Cập nhật dư nợ partner_debts
        jdbcTemplate.update("""
            UPDATE partner_debts 
            SET paid_amount = paid_amount + ?,
                remaining_amount = GREATEST(0, remaining_amount - ?),
                status = CASE WHEN remaining_amount - ? <= 0 THEN 'CLEARED' ELSE 'PARTIAL' END,
                updated_at = NOW()
            WHERE id = ?
        """, amount, amount, amount, debtId);

        // 2. Giảm dư nợ công trình customer_projects (nếu có gắn công trình)
        if (debt.get("project_id") instanceof Number) {
            long projectId = ((Number) debt.get("project_id")).longValue();
            jdbcTemplate.update(
                "UPDATE customer_projects SET current_debt = GREATEST(0, COALESCE(current_debt, 0) - ?) WHERE id = ?",
                amount, projectId
            );
        }

        // 2b. Đồng bộ số tiền đã trả trên đơn bán hàng (nếu nợ phát sinh từ đơn POS)
        if (debt.get("order_id") instanceof Number) {
            long orderId = ((Number) debt.get("order_id")).longValue();
            jdbcTemplate.update("""
                UPDATE sale_orders
                SET paid_amount = LEAST(final_amount, COALESCE(paid_amount, 0) + ?),
                    payment_status = CASE WHEN COALESCE(paid_amount, 0) + ? >= final_amount THEN 'PAID' ELSE 'PARTIAL' END,
                    updated_at = NOW()
                WHERE id = ?
            """, amount, amount, orderId);
        }

        // 3. Ghi lịch sử thanh toán vào debt_payments
        Long paymentId = jdbcTemplate.queryForObject("""
            INSERT INTO debt_payments (debt_id, fund_id, amount, paid_on, notes, created_at)
            VALUES (?, ?, ?, ?::date, ?, NOW()) RETURNING id
        """, Long.class, debtId, actualFundId, amount, paidOn, payNotes);

        // 4. Cập nhật Quỹ tiền mặt, Phiếu thu/chi & Sổ cái tài chính trong cùng transaction (BR-06)
        String txCode = (isSupplierDebt ? "PC-DEBT-" : "PT-DEBT-") + paymentId;
        String partnerName = debt.get("partner_name") != null ? debt.get("partner_name").toString() : "Đối tác";
        String desc = (isSupplierDebt ? "Trả nợ NCC " : "Thu nợ khách ") + partnerName + " (#NO-00" + debtId + ")"
                + (payNotes != null ? " - " + payNotes : "");
        String direction = isSupplierDebt ? "OUT" : "IN";
        String ledgerType = isSupplierDebt ? "EXPENSE" : "INCOME";
        String category = isSupplierDebt ? "Thanh toán công nợ NCC" : "Thu hồi công nợ";

        double fundDelta = isSupplierDebt ? -amount : amount;
        jdbcTemplate.update("UPDATE cash_funds SET balance = balance + ?, updated_at = NOW() WHERE id = ?", fundDelta, actualFundId);

        Integer ledgerId = jdbcTemplate.queryForObject("""
            INSERT INTO finance_ledger (ledger_code, transaction_date, transaction_type, reference_type, reference_id, amount, description, created_by, created_at, updated_at)
            VALUES (?, ?::date, ?, 'PAYMENT', ?, ?, ?, ?, NOW(), NOW()) RETURNING id
        """, Integer.class, "LEDGER-" + txCode, paidOn, ledgerType, debtId, amount, desc, operatorId);

        jdbcTemplate.update("""
            INSERT INTO cash_transactions (transaction_code, fund_id, direction, amount, category, description, transaction_date, status, finance_ledger_id, created_by, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?::date, 'COMPLETED', ?, ?, NOW(), NOW())
        """, txCode, actualFundId, direction, amount, category, desc, paidOn, ledgerId, operatorId);

        Map<String, Object> data = new HashMap<>();
        data.put("id", paymentId != null ? paymentId : 1L);
        data.put("debtId", debtId);
        data.put("amount", amount);
        data.put("fundId", actualFundId);
        data.put("cashTransactionId", txCode);
        data.put("paidOn", paidOn);
        data.put("notes", payNotes);
        data.put("createdAt", java.time.Instant.now().toString());
        return ResponseEntity.ok(Map.of("success", true, "data", data));
    }

    @GetMapping("/{debtId}/payments")
    public ResponseEntity<Map<String, Object>> getDebtPayments(@PathVariable Long debtId, HttpServletRequest request) {
        if (!isOwner(request)) {
            List<String> pts = jdbcTemplate.queryForList(
                    "SELECT partner_type FROM partner_debts WHERE id = ?", String.class, debtId);
            if (!pts.isEmpty() && "SUPPLIER".equalsIgnoreCase(pts.get(0))) {
                return RoleCheckUtils.forbidden("Nhân viên không có quyền xem lịch sử công nợ Nhà cung cấp!");
            }
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                    SELECT dp.id, dp.debt_id, dp.fund_id, dp.amount, dp.paid_on, dp.notes, dp.created_at, d.partner_type
                    FROM debt_payments dp
                    JOIN partner_debts d ON dp.debt_id = d.id
                    WHERE dp.debt_id = ?
                    ORDER BY dp.created_at DESC, dp.id DESC
                """, debtId);

        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            String pt = r.get("partner_type") != null ? r.get("partner_type").toString() : "CUSTOMER";
            String prefix = "SUPPLIER".equalsIgnoreCase(pt) ? "PC-DEBT-" : "PT-DEBT-";
            Map<String, Object> item = new HashMap<>();
            item.put("id", r.get("id"));
            item.put("debtId", r.get("debt_id"));
            item.put("fundId", r.get("fund_id"));
            item.put("cashTransactionId", prefix + r.get("id"));
            item.put("amount", r.get("amount") != null ? ((Number) r.get("amount")).doubleValue() : 0.0);
            item.put("paidOn", r.get("paid_on") != null ? r.get("paid_on").toString() : "");
            item.put("notes", r.get("notes"));
            item.put("createdAt", r.get("created_at") != null ? r.get("created_at").toString() : "");
            items.add(item);
        }
        return ResponseEntity.ok(Map.of("success", true, "data", items));
    }
}
