package com.ssafy.hotelpms.common.auth.controller;

import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginRequest;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.interceptor.AllowRoles;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.auth.service.AuthService;
import com.ssafy.hotelpms.common.response.BaseResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@AllowRoles(Role.HOUSEKEEPING)
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public BaseResponse<LoginUser> login(@RequestBody @Valid LoginRequest body, HttpServletRequest request) {
        LoginUser user = authService.login(body.loginId(), body.password());
        invalidate(request.getSession(false));
        request.getSession(true).setAttribute(LoginUser.SESSION_KEY, user);
        return BaseResponse.success(user);
    }

    @PostMapping("/logout")
    public BaseResponse<Void> logout(HttpServletRequest request) {
        invalidate(request.getSession(false));
        return BaseResponse.voidSuccess();
    }

    @GetMapping("/me")
    public BaseResponse<LoginUser> me(@CurrentUser LoginUser user) {
        return BaseResponse.success(user);
    }

    private void invalidate(HttpSession session) {
        if (session != null) {
            session.invalidate();
        }
    }
}
