package com.mediconnect.security;

import com.mediconnect.entity.enums.UserRole;

public record AuthenticatedUser(Long userId, String email, UserRole role) {

    @Override
    public String toString() {
        return email;
    }
}
