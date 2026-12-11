package com.retail.assistant.controller.system;

import com.retail.assistant.domain.service.sales.SaleReturnService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/sales-orders")
public class SaleReturnController {

    private final SaleReturnService saleReturnService;

    public SaleReturnController(SaleReturnService saleReturnService) {
        this.saleReturnService = saleReturnService;
    }

    @PostMapping("/{id}/return")
    public ResponseEntity<?> returnOrderItems(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request
    ) {
        try {
            Long currentUserId = null;
            Object uidObj = request.getAttribute("authenticatedUserId");
            if (uidObj instanceof Number) {
                currentUserId = ((Number) uidObj).longValue();
            }
            String userRole = null;
            Object roleObj = request.getAttribute("authenticatedRole");
            if (roleObj != null) {
                userRole = roleObj.toString();
            }

            Map<String, Object> result = saleReturnService.processReturn(id, body != null ? body : Map.of(), currentUserId, userRole);
            return ResponseEntity.ok(Map.of(
                "success", true,
                "data", result,
                "message", "Lập phiếu trả hàng thành công"
            ));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                "success", false,
                "error", "RETURN_FAILED",
                "message", e.getMessage()
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "success", false,
                "error", "INTERNAL_ERROR",
                "message", "Lỗi xử lý trả hàng: " + e.getMessage()
            ));
        }
    }
}

