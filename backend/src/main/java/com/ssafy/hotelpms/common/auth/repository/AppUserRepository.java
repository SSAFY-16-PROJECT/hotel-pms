package com.ssafy.hotelpms.common.auth.repository;

import com.ssafy.hotelpms.common.auth.domain.AppUser;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByLoginId(String loginId);
}
