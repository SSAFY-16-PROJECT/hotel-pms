package com.ssafy.hotelpms.ai.assistant.listener;

import com.ssafy.hotelpms.ai.assistant.repository.AssistantMemoryRepository;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class AssistantSessionListener implements HttpSessionListener {

    private final AssistantMemoryRepository memoryRepository;

    @Override
    public void sessionDestroyed(HttpSessionEvent event) {
        if (!(event.getSession().getAttribute(LoginUser.SESSION_KEY) instanceof LoginUser user)) {
            return;
        }
        // 지우기가 실패해도 로그아웃은 막지 않음
        try {
            memoryRepository.deleteUser(user.id());
        } catch (RuntimeException e) {
            log.error("비서 대화 기록 삭제 실패: userId={}", user.id(), e);
        }
    }
}
