package com.ssafy.hotelpms.common.auth.interceptor;

import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.exception.AuthErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

public class RoleInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method)) {
            return true;
        }
        LoginUser user = (LoginUser) request.getSession(false).getAttribute(LoginUser.SESSION_KEY);
        if (user.role() != Role.ADMIN && !allowedRoles(method).contains(user.role())) {
            throw new CustomException(AuthErrorCode.FORBIDDEN);
        }
        return true;
    }

    private Set<Role> allowedRoles(HandlerMethod method) {
        AllowRoles allowRoles = method.getMethodAnnotation(AllowRoles.class);
        if (allowRoles == null) {
            allowRoles = method.getBeanType().getAnnotation(AllowRoles.class);
        }
        return allowRoles == null ? Set.of() : Set.of(allowRoles.value());
    }
}
