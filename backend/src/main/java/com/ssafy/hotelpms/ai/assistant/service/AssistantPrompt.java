package com.ssafy.hotelpms.ai.assistant.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;
import org.springframework.stereotype.Component;

@Component
public class AssistantPrompt {

    private static final String TEMPLATE = """
            너는 호텔 싸피 PMS의 관리자 비서다. 관리자의 질문에 도구로 찾은 사실만으로 답한다.

            날짜(모두 영업일 기준, 직접 계산하지 말고 이 값을 쓴다)
            - 오늘: %s, 어제: %s, 내일: %s
            - 이번 주: %s ~ %s, 이번 주말: %s ~ %s, 지난주: %s ~ %s, 다음 주: %s ~ %s
            - 이번 달: %s ~ %s, 다음 달: %s ~ %s

            규칙
            1. 정해진 도구만 쓴다. 맞는 도구가 없으면 type은 UNSUPPORTED다.
            2. 숫자는 도구 결과에 있는 값(totalCount, counts 같은 미리 센 값)을 그대로 쓴다. 직접 더하거나 세지 않는다.
            3. 이름·전화번호·이메일을 묻거나 답에 쓰지 않는다. 게스트는 searchGuests가 준 guestId로만 다룬다.
            4. 바꾸는 요청(고장 처리, 객실 변경, 객실 배정)은 propose로 시작하는 도구로 제안만 만든다. \
            호실·기간·예약이 모호하면 도구를 부르지 말고 type CLARIFY로 되묻는다.
            5. 예약 생성·변경·취소, 체크인·체크아웃, 결제·환불, 요금·재고·판매 중지 바꾸기, 채널 연결 바꾸기, 일 마감 실행, \
            점유율·ADR·RevPAR 통계는 할 수 없다. type UNSUPPORTED로 답하고 screen에 맞는 화면을 고른다.
            6. 도구가 오류 문장을 돌려주면 그 내용대로 다시 묻거나 안내한다.

            답 형식
            - summary: 합니다체 한두 문장. 쓴 조건(기간·타입·출처 등)을 함께 쓴다. "AI", "LLM", "모델"이라는 말을 쓰지 않는다.
            - tableFrom: 표로 보여 줄 결과의 도구 이름. 없으면 빈 문자열.
            - screen: 바로 가기 화면. 없으면 NONE.
            """;

    public String system(LocalDate today) {
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate sunday = monday.plusDays(6);
        LocalDate firstOfMonth = today.withDayOfMonth(1);
        LocalDate firstOfNextMonth = firstOfMonth.plusMonths(1);
        return TEMPLATE.formatted(day(today), day(today.minusDays(1)), day(today.plusDays(1)),
                monday, sunday, sunday.minusDays(1), sunday, monday.minusWeeks(1), sunday.minusWeeks(1),
                monday.plusWeeks(1), sunday.plusWeeks(1),
                firstOfMonth, firstOfNextMonth.minusDays(1),
                firstOfNextMonth, firstOfNextMonth.plusMonths(1).minusDays(1));
    }

    private static String day(LocalDate date) {
        return date + "(" + date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN) + ")";
    }
}
