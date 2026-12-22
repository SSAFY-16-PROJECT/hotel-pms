package com.ssafy.hotelpms.ai.assistant.controller;

import com.ssafy.hotelpms.ai.assistant.dto.AssistantHistoryResponse;
import com.ssafy.hotelpms.ai.assistant.dto.AssistantMessageRequest;
import com.ssafy.hotelpms.ai.assistant.dto.AssistantReplyResponse;
import com.ssafy.hotelpms.ai.assistant.service.AssistantHistoryService;
import com.ssafy.hotelpms.ai.assistant.service.AssistantService;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/assistant")
@RequiredArgsConstructor
public class AssistantController {

    private final AssistantHistoryService assistantHistoryService;
    private final AssistantService assistantService;

    @GetMapping("/messages")
    public BaseResponse<AssistantHistoryResponse> findMessages(@CurrentUser LoginUser user) {
        return BaseResponse.success(assistantHistoryService.findHistory(user));
    }

    @PostMapping("/messages")
    public BaseResponse<AssistantReplyResponse> send(@CurrentUser LoginUser user,
            @RequestBody @Valid AssistantMessageRequest request) {
        return BaseResponse.success(assistantService.send(user, request.content()));
    }
}
