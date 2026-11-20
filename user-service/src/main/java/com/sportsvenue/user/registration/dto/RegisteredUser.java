package com.sportsvenue.user.registration.dto;

import java.util.List;

public record RegisteredUser(
        Long userId,
        String phone,
        String nickname,
        String accountStatus,
        List<String> roles
) {
}