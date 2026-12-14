package com.ssafy.hotelpms.common.auth.service;

import com.ssafy.hotelpms.common.auth.dto.UserResponse;
import com.ssafy.hotelpms.common.auth.repository.AppUserRepository;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final AppUserRepository appUserRepository;

    public UserService(AppUserRepository appUserRepository) {
        this.appUserRepository = appUserRepository;
    }

    @Transactional(readOnly = true)
    public List<UserResponse> findAll() {
        return appUserRepository.findAll().stream()
                .map(UserResponse::from)
                .sorted(Comparator.comparing(UserResponse::role).thenComparing(UserResponse::loginId))
                .toList();
    }
}
