package com.ssafy.mockota.notif;

import com.ssafy.mockota.notif.OutboundRepository.LogRow;

public final class ResultLabels {

    private ResultLabels() {
    }

    public static String of(LogRow row) {
        if ("HOLD".equals(row.trigger())) {
            return "보내지 않고 잡아 둠";
        }
        Integer status = row.httpStatus();
        if (status == null) {
            return "연결 실패";
        }
        return switch (status) {
            case 200 -> "DUPLICATE".equals(row.pmsResult()) || row.replay()
                    ? "200 · 중복, 같은 결과"
                    : "200 · 반영(v" + row.revision() + ")";
            case 202 -> "NO_ORIGINAL".equals(row.holdReason())
                    ? "202 · 보류(원 예약 아직 없음)"
                    : "202 · 보류(확인 필요)";
            case 400 -> "400 · 형식 오류";
            case 401 -> "401 · 서명 오류";
            case 409 -> "409 · 같은 ID 다른 내용";
            case 422 -> "422 · " + unprocessable(row.pmsCode());
            case 503 -> "503 · 일시 오류";
            default -> status >= 500 ? status + " · 서버 오류" : status + " · 실패";
        };
    }

    private static String unprocessable(String code) {
        if (code == null) {
            return "처리 못 함";
        }
        return switch (code) {
            case "H002" -> "매핑 없음";
            case "H019" -> "원 예약 없음";
            case "H011" -> "확인 필요(투숙 중)";
            default -> "처리 못 함";
        };
    }
}
