package com.retail.assistant.controller.system;

import com.retail.assistant.domain.service.finance.CashShiftService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/shifts")
public class CashShiftController {

    private final CashShiftService cashShiftService;

    public CashShiftController(CashShiftService cashShiftService) {
        this.cashShiftService = cashShiftService;
    }

    @GetMapping("/current")
    public ResponseEntity<?> getCurrentShift(HttpServletRequest request) {
        Long currentUserId = extractUserId(request);
        return ResponseEntity.ok(Map.of(
            "success", true,
            "data", cashShiftService.getCurrentShift(currentUserId)
        ));
    }

    @PostMapping("/open")
    public ResponseEntity<?> openShift(@RequestBody(required = false) Map<String, Object> body, HttpServletRequest request) {
        try {
            Long currentUserId = extractUserId(request);
            Map<String, Object> result = cashShiftService.openShift(currentUserId, body != null ? body : Map.of());
            return ResponseEntity.ok(Map.of(
                "success", true,
                "data", result,
                "message", "Mở ca thu ngân thành công"
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                "success", false,
                "message", e.getMessage()
            ));
        }
    }

    @PostMapping("/{id}/close")
    public ResponseEntity<?> closeShift(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body, HttpServletRequest request) {
        try {
            Long currentUserId = extractUserId(request);
            Map<String, Object> result = cashShiftService.closeShift(id, currentUserId, body != null ? body : Map.of());
            return ResponseEntity.ok(Map.of(
                "success", true,
                "data", result,
                "message", "Chốt ca thu ngân thành công"
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                "success", false,
                "message", e.getMessage()
            ));
        }
    }

    @GetMapping("/history")
    public ResponseEntity<?> getShiftHistory(HttpServletRequest request) {
        Long currentUserId = extractUserId(request);
        String userRole = extractUserRole(request);
        return ResponseEntity.ok(Map.of(
            "success", true,
            "data", cashShiftService.getShiftHistory(currentUserId, userRole)
        ));
    }

    private Long extractUserId(HttpServletRequest request) {
        Object uidObj = request.getAttribute("authenticatedUserId");
        if (uidObj instanceof Number) {
            return ((Number) uidObj).longValue();
        }
        return 1L;
    }

    private String extractUserRole(HttpServletRequest request) {
        Object roleObj = request.getAttribute("authenticatedRole");
        return roleObj != null ? roleObj.toString() : "STAFF";
    }
}

