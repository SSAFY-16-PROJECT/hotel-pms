package com.ssafy.hotelpms.common.auth.dto;

import com.ssafy.hotelpms.common.auth.domain.AppUser;
import com.ssafy.hotelpms.common.auth.domain.Role;
import java.io.Serializable;

public record LoginUser(long id, String loginId, String name, Role role) implements Serializable {

    public static final String SESSION_KEY = "LOGIN_USER";

    public static LoginUser from(AppUser user) {
        return new LoginUser(user.getId(), user.getLoginId(), user.getName(), user.getRole());
    }
}
