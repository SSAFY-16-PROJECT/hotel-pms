package com.ssafy.hotelpms.common.auth.dto;

import com.ssafy.hotelpms.common.auth.domain.AppUser;
import com.ssafy.hotelpms.common.auth.domain.Role;

public record UserResponse(long id, String loginId, String name, Role role, boolean active) {

    public static UserResponse from(AppUser user) {
        return new UserResponse(user.getId(), user.getLoginId(), user.getName(), user.getRole(), user.isActive());
    }
}
