package com.retail.assistant.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Map;

public final class RoleCheckUtils {

    private RoleCheckUtils() {}

    public static boolean isOwner(HttpServletRequest request) {
        if (request != null) {
            Object roleObj = request.getAttribute("authenticatedRole");
            if (roleObj != null) {
                String role = roleObj.toString().toUpperCase().replace("ROLE_", "");
                if (role.contains("OWNER") || role.contains("ADMIN")) {
                    return true;
                }
                return false;
            }
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getAuthorities() != null) {
            for (GrantedAuthority ga : auth.getAuthorities()) {
                String a = ga.getAuthority().toUpperCase();
                if (a.contains("OWNER") || a.contains("ADMIN")) {
                    return true;
                }
            }
        }
        return false;
    }

    public static Long getUserId(HttpServletRequest request) {
        if (request == null) return null;
        Object uidObj = request.getAttribute("authenticatedUserId");
        if (uidObj instanceof Number) {
            return ((Number) uidObj).longValue();
        }
        if (uidObj != null) {
            try {
                return Long.parseLong(uidObj.toString());
            } catch (NumberFormatException ignored) {}
        }
        return null;
    }

    public static ResponseEntity<Map<String, Object>> forbidden(String message) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                "success", false,
                "error", "FORBIDDEN",
                "message", message
        ));
    }
}
