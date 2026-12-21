package com.ssafy.hotelpms.ai.assistant.controller;

import com.ssafy.hotelpms.ai.assistant.dto.AssistantHistoryResponse;
import com.ssafy.hotelpms.ai.assistant.service.AssistantHistoryService;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/assistant")
@RequiredArgsConstructor
public class AssistantController {

    private final AssistantHistoryService assistantHistoryService;

    @GetMapping("/messages")
    public BaseResponse<AssistantHistoryResponse> findMessages(@CurrentUser LoginUser user) {
        return BaseResponse.success(assistantHistoryService.findHistory(user));
    }
}
