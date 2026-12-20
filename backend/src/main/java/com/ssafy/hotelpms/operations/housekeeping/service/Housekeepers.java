package com.ssafy.hotelpms.operations.housekeeping.service;

import com.ssafy.hotelpms.common.auth.domain.AppUser;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.repository.AppUserRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// 계정은 시드 10명 안팎이라 전부 읽어 거름
@Component
@RequiredArgsConstructor
public class Housekeepers {

    private final AppUserRepository appUserRepository;

    public Roster load() {
        List<AppUser> users = appUserRepository.findAll();
        List<AppUser> active = users.stream()
                .filter(user -> user.getRole() == Role.HOUSEKEEPING && user.isActive())
                .sorted(Comparator.comparing(AppUser::getName).thenComparing(AppUser::getId))
                .toList();
        Map<Long, String> names = users.stream().collect(Collectors.toMap(AppUser::getId, AppUser::getName));
        return new Roster(active, names);
    }

    // active: 사용 중인 하우스키핑 계정(이름 순), names: 담당자 이름(사용 안 함 계정 포함)
    public record Roster(List<AppUser> active, Map<Long, String> names) {

        public String nameOf(Long userId) {
            return userId == null ? null : names.get(userId);
        }
    }
}
