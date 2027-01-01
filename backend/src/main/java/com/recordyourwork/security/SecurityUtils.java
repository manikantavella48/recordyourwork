package com.recordyourwork.security;

import com.recordyourwork.common.UnauthorizedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static UserPrincipal getCurrentPrincipal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof UserPrincipal principal)) {
            throw new UnauthorizedException("Authentication required");
        }
        return principal;
    }

    public static Long getCurrentUserId() {
        return getCurrentPrincipal().getUserId();
    }

    public static String getCurrentUserEmail() {
        return getCurrentPrincipal().getUsername();
    }
}
