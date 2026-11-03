package com.worksphere.backend.common;

import com.worksphere.backend.exception.UnauthorizedException;
import org.springframework.security.core.Authentication;

public final class CurrentUser {

    private CurrentUser() {
    }

    /** The JWT subject is the numeric user id. */
    public static Long id(Authentication authentication) {
        if (authentication == null) {
            throw new UnauthorizedException("Authentication required");
        }
        try {
            return Long.valueOf(authentication.getName());
        } catch (NumberFormatException e) {
            throw new UnauthorizedException("Invalid authentication token");
        }
    }
}
