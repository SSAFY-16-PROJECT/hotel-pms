package com.ssafy.hotelpms.common.auth.service;

import com.ssafy.hotelpms.common.auth.domain.AppUser;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.exception.AuthErrorCode;
import com.ssafy.hotelpms.common.auth.repository.AppUserRepository;
import com.ssafy.hotelpms.common.exception.CustomException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AuthService {

    private final AppUserRepository appUserRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthService(AppUserRepository appUserRepository, PasswordEncoder passwordEncoder) {
        this.appUserRepository = appUserRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public LoginUser login(String loginId, String password) {
        return appUserRepository.findByLoginId(loginId)
                .filter(AppUser::canLogin)
                .filter(user -> passwordEncoder.matches(password, user.getPasswordHash()))
                .map(LoginUser::from)
                .orElseThrow(() -> new CustomException(AuthErrorCode.LOGIN_FAILED));
    }
}
