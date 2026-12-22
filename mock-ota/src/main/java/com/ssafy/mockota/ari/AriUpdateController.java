package com.ssafy.mockota.ari;

import com.ssafy.mockota.common.ApiResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/channel")
public class AriUpdateController {

    private final AriUpdateService ariUpdateService;

    public AriUpdateController(AriUpdateService ariUpdateService) {
        this.ariUpdateService = ariUpdateService;
    }

    @PostMapping("/ari-updates")
    public ApiResponse<AriUpdateResponse> receive(
            @RequestHeader(value = "X-Sent-At", required = false) String sentAt,
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestBody(required = false) byte[] body) {
        return ApiResponse.ok(ariUpdateService.receive(sentAt, signature, body == null ? new byte[0] : body));
    }
}
