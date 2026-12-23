package com.ssafy.hotelpms.operations.frontdesk;

import static com.ssafy.hotelpms.operations.frontdesk.FrontDeskTestData.STD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract.CheckInCommand;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CheckInApiTest {

    private static final LocalDate DEC_04 = LocalDate.parse("2026-12-04");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    DataSource dataSource;

    @MockitoSpyBean
    SalesContractService salesContract;

    FrontDeskTestData data;
    MockHttpSession admin;
    long adminId;
    Map<Long, ReservationView> views;
    long guestId;
    long reservationId;
    long roomId;
    long folioId;

    @BeforeEach
    void setUp() {
        data = new FrontDeskTestData(jdbcTemplate);
        data.resetBase();
        admin = data.login("checkin-admin", Role.ADMIN);
        adminId = data.user("checkin-admin", Role.ADMIN);
        views = new ConcurrentHashMap<>();
        doAnswer(invocation -> ((Collection<?>) invocation.getArgument(0)).stream()
                .map(views::get)
                .filter(Objects::nonNull)
                .toList())
                .when(salesContract).findReservations(anyCollection());
        doAnswer(invocation -> {
            CheckInCommand command = invocation.getArgument(0);
            ReservationView view = views.get(command.reservationId());
            return FrontDeskTestData.summary(view, "IN_HOUSE", command.actualGuestId(), view.version() + 1);
        }).when(salesContract).checkIn(any());

        guestId = data.guest("김민지", null);
        reservationId = reservation(guestId, "김민지", "2026-12-04", "2026-12-06");
        roomId = data.room("7101", STD, "INSPECTED");
        data.assignment(reservationId, roomId, "2026-12-04", "2026-12-06");
        folioId = data.folio(reservationId, null);
        data.item(folioId, "PAYMENT", "PREPAID", -300000, "CARD", null, "2026-11-20", adminId);
    }

    @Test
    @DisplayName("체크인: 계약 ①, 투숙 기록(신분 확인 시각·직원), 카드 가승인 기록")
    void checkIn_basic_createsStay() throws Exception {
        checkIn(reservationId, """
                { "version": 3, "idChecked": true, "preauthAmount": 200000 }
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reservationId").value(reservationId))
                .andExpect(jsonPath("$.data.status").value("IN_HOUSE"))
                .andExpect(jsonPath("$.data.version").value(4))
                .andExpect(jsonPath("$.data.guestId").value(guestId))
                .andExpect(jsonPath("$.data.roomNo").value("7101"))
                .andExpect(jsonPath("$.data.earlyCheckIn").value(false))
                .andExpect(jsonPath("$.data.folioId").value(folioId));

        verify(salesContract).checkIn(new CheckInCommand(reservationId, DEC_04, adminId, 3, null));
        Map<String, Object> stay = jdbcTemplate.queryForMap("SELECT * FROM stay WHERE reservation_id = ?",
                reservationId);
        assertThat(stay.get("id_checked_by")).isEqualTo(adminId);
        assertThat(stay.get("id_checked_at")).isNotNull().isEqualTo(stay.get("checked_in_at"));
        assertThat(stay.get("checked_out_at")).isNull();
        assertThat(stay.get("early_check_in")).isEqualTo(false);
        assertThat(jdbcTemplate.queryForObject("SELECT preauth_amount FROM folio WHERE id = ?", Long.class,
                folioId)).isEqualTo(200000L);
        assertThat(guestAudits(guestId)).isZero();
    }

    @Test
    @DisplayName("얼리 체크인: 체크인일 + 체크인 시각 전이면 표시, 요금 전기는 EARLY_CHECKIN 항목")
    void checkIn_early_postsFee() throws Exception {
        long id = reservation(guestId, "김민지", "2099-01-01", "2099-01-02");
        data.assignment(id, data.room("7102", STD, "CLEAN"), "2099-01-01", "2099-01-02");
        long folio = data.folio(id, null);

        checkIn(id, """
                { "version": 3, "idChecked": true, "earlyFee": 30000 }
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.earlyCheckIn").value(true));

        Map<String, Object> item = jdbcTemplate.queryForMap(
                "SELECT item_type, code, amount, business_date, created_by FROM folio_item WHERE folio_id = ?", folio);
        assertThat(item.get("item_type")).isEqualTo("INCIDENTAL");
        assertThat(item.get("code")).isEqualTo("EARLY_CHECKIN");
        assertThat(item.get("amount")).isEqualTo(30000L);
        assertThat(item.get("business_date").toString()).isEqualTo("2026-12-04");
        assertThat(item.get("created_by")).isEqualTo(adminId);
        assertThat(jdbcTemplate.queryForObject("SELECT early_check_in FROM stay WHERE reservation_id = ?",
                Boolean.class, id)).isTrue();
    }

    @Test
    @DisplayName("입력 오류 400: 신분증 미확인, 빈 연락처, 0원 이하 금액, 버전 없음, 얼리가 아닌데 요금")
    void checkIn_invalidInput_returns400() throws Exception {
        expectFieldError(checkIn(reservationId, "{ \"version\": 3 }"), "idChecked")
                .andExpect(jsonPath("$.data[0].message").value("신분증 확인이 필요합니다"));
        expectFieldError(checkIn(reservationId, "{ \"version\": 3, \"idChecked\": true, \"phone\": \" \" }"),
                "phone");
        expectFieldError(checkIn(reservationId, "{ \"version\": 3, \"idChecked\": true, \"earlyFee\": 0 }"),
                "earlyFee")
                .andExpect(jsonPath("$.data[0].message").value("0원보다 큰 금액을 입력하십시오"));
        expectFieldError(checkIn(reservationId, "{ \"version\": 3, \"idChecked\": true, \"preauthAmount\": -1 }"),
                "preauthAmount");
        expectFieldError(checkIn(reservationId, "{ \"idChecked\": true }"), "version");
        expectFieldError(checkIn(reservationId, "{ \"version\": 3, \"idChecked\": true, \"earlyFee\": 30000 }"),
                "earlyFee");

        verify(salesContract, never()).checkIn(any());
        assertThat(stayCount(reservationId)).isZero();
    }

    @Test
    @DisplayName("연락처 고침: 정규화해 저장, 감사 로그 UPDATE(GUEST) 가린 값. 다른 게스트 번호면 422 O008")
    void checkIn_phoneFix_updatesGuest() throws Exception {
        String newPhone = data.newPhone();

        checkIn(reservationId, """
                { "version": 3, "idChecked": true, "phone": "%s" }
                """.formatted(newPhone))
                .andExpect(status().isOk());

        String normalized = "+82" + newPhone.replace("-", "").substring(1);
        assertThat(data.phone(guestId)).isEqualTo(normalized);
        String after = jdbcTemplate.queryForObject("""
                SELECT after::text FROM audit_log WHERE target_type = 'GUEST' AND target_id = ? AND action = 'UPDATE'
                """, String.class, guestId);
        assertThat(after).contains("phone").doesNotContain(normalized.substring(3));

        long otherGuest = data.guest("다른사람", null);
        long id = reservation(otherGuest, "다른사람", "2026-12-04", "2026-12-05");
        data.assignment(id, data.room("7103", STD, "CLEAN"), "2026-12-04", "2026-12-05");
        data.folio(id, null);
        checkIn(id, """
                { "version": 3, "idChecked": true, "phone": "%s" }
                """.formatted(newPhone))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O008"));
        assertThat(stayCount(id)).isZero();
    }

    @Test
    @DisplayName("연락처 고침: 가린 번호와 짧은 번호는 400, 게스트 번호는 그대로")
    void checkIn_maskedOrShortPhone_rejected() throws Exception {
        String before = data.phone(guestId);

        for (String phone : List.of("010-****-1329", "1")) {
            expectFieldError(checkIn(reservationId, """
                    { "version": 3, "idChecked": true, "phone": "%s" }
                    """.formatted(phone)), "phone")
                    .andExpect(jsonPath("$.data[0].message").value("전화번호를 확인하십시오"));
        }

        assertThat(data.phone(guestId)).isEqualTo(before);
        assertThat(stayCount(reservationId)).isZero();
    }

    @Test
    @DisplayName("이름 확인 필요: 선택 없으면 400 identity, 같은 사람은 신분증 이름으로 게스트 이름 고침")
    void checkIn_nameCheckSame_fixesName() throws Exception {
        long misnamed = data.guest("김민수", null);
        long id = reservation(misnamed, "김민지", "2026-12-04", "2026-12-05");
        data.assignment(id, data.room("7104", STD, "CLEAN"), "2026-12-04", "2026-12-05");
        data.folio(id, null);

        expectFieldError(checkIn(id, "{ \"version\": 3, \"idChecked\": true }"), "identity");
        expectFieldError(checkIn(id, """
                { "version": 3, "idChecked": true, "identity": "SAME", "nameFix": { "nameKo": " " } }
                """), "nameFix");

        checkIn(id, """
                { "version": 3, "idChecked": true, "identity": "SAME", "nameFix": { "nameKo": "김민지" } }
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.guestId").value(misnamed));

        assertThat(jdbcTemplate.queryForObject("SELECT name_ko FROM guest WHERE id = ?", String.class, misnamed))
                .isEqualTo("김민지");
        assertThat(guestAudits(misnamed)).isEqualTo(1);
        verify(salesContract).checkIn(new CheckInCommand(id, DEC_04, adminId, 3, null));
    }

    @Test
    @DisplayName("이름 확인 필요·다른 사람: 계약 ⑫로 실제 투숙객을 만들어 계약 ①에 넘김, 한글 이름은 name_ko")
    void checkIn_nameCheckOther_passesActualGuest() throws Exception {
        long booker = data.guest("김민수", null);
        long id = reservation(booker, "김민지", "2026-12-04", "2026-12-05");
        data.assignment(id, data.room("7105", STD, "CLEAN"), "2026-12-04", "2026-12-05");
        data.folio(id, null);
        String actualPhone = data.newPhone();

        expectFieldError(checkIn(id, """
                { "version": 3, "idChecked": true, "identity": "OTHER", "actualGuest": { "name": "박지훈" } }
                """), "actualGuest.phone");
        expectFieldError(checkIn(id, """
                { "version": 3, "idChecked": true, "identity": "OTHER",
                  "actualGuest": { "name": "박지훈", "phone": "없는 번호" } }
                """), "actualGuest.phone")
                .andExpect(jsonPath("$.data[0].message").value("전화번호를 확인하십시오"));
        expectFieldError(checkIn(id, """
                { "version": 3, "idChecked": true, "identity": "OTHER",
                  "actualGuest": { "name": "%s", "phone": "%s" } }
                """.formatted("박".repeat(51), data.newPhone())), "actualGuest.name");

        long actualGuestId = longAt(checkIn(id, """
                { "version": 3, "idChecked": true, "identity": "OTHER",
                  "actualGuest": { "name": "박지훈", "phone": "%s", "nationality": "kr" } }
                """.formatted(actualPhone))
                .andExpect(status().isOk()), "$.data.guestId");

        assertThat(actualGuestId).isNotEqualTo(booker);
        Map<String, Object> actual = jdbcTemplate.queryForMap(
                "SELECT name_ko, name_en, nationality FROM guest WHERE id = ?", actualGuestId);
        assertThat(actual.get("name_ko")).isEqualTo("박지훈");
        assertThat(actual.get("name_en")).isNull();
        assertThat(actual.get("nationality")).isEqualTo("KR");
        assertThat(jdbcTemplate.queryForObject("SELECT name_ko FROM guest WHERE id = ?", String.class, booker))
                .isEqualTo("김민수");
        verify(salesContract).checkIn(new CheckInCommand(id, DEC_04, adminId, 3, actualGuestId));
    }

    @Test
    @DisplayName("다른 사람의 연락처가 예약 게스트나 이름이 다른 게스트의 번호면 400, 같은 이름의 기존 게스트면 그 게스트로 체크인")
    void checkIn_otherWithKnownPhone() throws Exception {
        long booker = data.guest("김민수", null);
        long registered = data.guest("박지훈", null);
        long id = reservation(booker, "김민지", "2026-12-04", "2026-12-05");
        data.assignment(id, data.room("7107", STD, "CLEAN"), "2026-12-04", "2026-12-05");
        data.folio(id, null);
        String body = """
                { "version": 3, "idChecked": true, "identity": "OTHER",
                  "actualGuest": { "name": "%s", "phone": "%s" } }
                """;

        for (long owner : List.of(booker, registered)) {
            expectFieldError(checkIn(id, body.formatted("김민지", phoneOf(owner))), "actualGuest.phone")
                    .andExpect(jsonPath("$.data[0].message").value("다른 게스트가 쓰는 번호입니다. 본인 연락처를 입력하십시오"));
        }
        assertThat(stayCount(id)).isZero();

        checkIn(id, body.formatted("박 지훈", phoneOf(registered)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.guestId").value(registered));
    }

    @Test
    @DisplayName("다른 사람의 영문 이름은 name_en(대문자·공백 하나)")
    void checkIn_otherWithEnglishName_storesNameEn() throws Exception {
        long booker = data.guest("김민수", null);
        long id = reservation(booker, "김민지", "2026-12-04", "2026-12-05");
        data.assignment(id, data.room("7106", STD, "CLEAN"), "2026-12-04", "2026-12-05");
        data.folio(id, null);

        long actualGuestId = longAt(checkIn(id, """
                { "version": 3, "idChecked": true, "identity": "OTHER",
                  "actualGuest": { "name": "john   smith", "phone": "%s" } }
                """.formatted(data.newPhone()))
                .andExpect(status().isOk()), "$.data.guestId");

        assertThat(jdbcTemplate.queryForObject("SELECT name_en FROM guest WHERE id = ?", String.class,
                actualGuestId)).isEqualTo("JOHN SMITH");
    }

    @Test
    @DisplayName("배정·청소 검사: 일부만 배정 422 O007, 청소 미완료 422 O006(호실 번호), 이전 손님 퇴실 지연 O006")
    void checkIn_roomChecks_reject() throws Exception {
        long partial = reservation(guestId, "김민지", "2026-12-04", "2026-12-06");
        data.assignment(partial, data.room("7107", STD, "CLEAN"), "2026-12-04", "2026-12-05");
        checkIn(partial, okBody())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O007"));

        jdbcTemplate.update("UPDATE room SET hk_status = 'DIRTY' WHERE id = ?", roomId);
        checkIn(reservationId, okBody())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O006"))
                .andExpect(jsonPath("$.message").value(
                        "7101호 청소가 끝나지 않아 체크인할 수 없습니다. 다른 호실을 배정하거나 청소 완료 후 다시 시도하십시오."));

        jdbcTemplate.update("UPDATE room SET hk_status = 'INSPECTED' WHERE id = ?", roomId);
        long previousGuest = data.guest("이전손님", null);
        long previous = data.reservation(previousGuest, "IN_HOUSE", "2026-12-02", "2026-12-04");
        data.assignment(previous, roomId, "2026-12-02", "2026-12-04");
        data.stay(previous, adminId, "2026-12-02T15:00:00+09:00", null);
        checkIn(reservationId, okBody())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O006"));

        verify(salesContract, never()).checkIn(any());
        assertThat(stayCount(reservationId)).isZero();
    }

    @Test
    @DisplayName("예약 상태: 도착 전이 아니면 409 S001, 예약이 없으면 404")
    void checkIn_invalidReservation_rejects() throws Exception {
        views.put(reservationId, FrontDeskTestData.view(reservationId, guestId, "김민지", "IN_HOUSE", STD, STD,
                "2026-12-04", "2026-12-06", 3));
        checkIn(reservationId, okBody())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("S001"));
        checkIn(Long.MAX_VALUE, okBody())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
    }

    @Test
    @DisplayName("일 마감 실행 기록이 잠겨 있으면 409 C006, 투숙 기록 없음")
    void checkIn_nightAuditRunning_returns409() throws Exception {
        jdbcTemplate.update("""
                INSERT INTO night_audit_run (business_date, trigger_type, status, run_by, started_at, attempt_count)
                VALUES (DATE '2026-12-04', 'MANUAL', 'RUNNING', ?, now(), 1)
                ON CONFLICT (business_date) DO NOTHING
                """, adminId);
        try (Connection auditConnection = dataSource.getConnection()) {
            auditConnection.setAutoCommit(false);
            try (Statement statement = auditConnection.createStatement()) {
                statement.execute("SELECT id FROM night_audit_run WHERE business_date = DATE '2026-12-04' "
                        + "FOR UPDATE NOWAIT");
            }

            checkIn(reservationId, okBody())
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("C006"));

            auditConnection.rollback();
        } finally {
            jdbcTemplate.update("DELETE FROM night_audit_run WHERE business_date = DATE '2026-12-04'");
        }
        assertThat(stayCount(reservationId)).isZero();
        verify(salesContract, never()).checkIn(any());
    }

    @Test
    @DisplayName("같은 예약 동시 체크인 5건: 1건만 성공, 나머지 409 S001, 투숙 기록 1건")
    void checkIn_concurrent_onlyOneSucceeds() throws Exception {
        int threads = 5;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<MockHttpServletResponse> responses = new ArrayList<>();
        try {
            List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return checkIn(reservationId, okBody()).andReturn().getResponse();
                }));
            }
            start.countDown();
            for (Future<MockHttpServletResponse> future : futures) {
                responses.add(future.get());
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(responses).filteredOn(response -> response.getStatus() == 200).hasSize(1);
        assertThat(responses).filteredOn(response -> response.getStatus() != 200)
                .allSatisfy(response -> {
                    assertThat(response.getStatus()).isEqualTo(409);
                    assertThat((String) JsonPath.read(response.getContentAsString(), "$.code")).isEqualTo("S001");
                });
        assertThat(stayCount(reservationId)).isEqualTo(1);
    }

    @Test
    @DisplayName("하우스키핑은 403")
    void checkIn_housekeeping_returns403() throws Exception {
        mockMvc.perform(post("/api/reservations/{id}/check-in", reservationId)
                        .session(data.login("checkin-hk", Role.HOUSEKEEPING))
                        .contentType(MediaType.APPLICATION_JSON).content(okBody()))
                .andExpect(status().isForbidden());
    }

    private long reservation(long ownerId, String bookedName, String checkIn, String checkOut) {
        long id = data.reservation(ownerId, "CONFIRMED", checkIn, checkOut);
        views.put(id, FrontDeskTestData.view(id, ownerId, bookedName, "CONFIRMED", STD, STD, checkIn, checkOut, 3));
        return id;
    }

    private ResultActions checkIn(long id, String body) throws Exception {
        return mockMvc.perform(post("/api/reservations/{id}/check-in", id).session(admin)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String okBody() {
        return "{ \"version\": 3, \"idChecked\": true }";
    }

    private static ResultActions expectFieldError(ResultActions actions, String field) throws Exception {
        return actions.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data[0].field").value(field));
    }

    private String phoneOf(long guestId) {
        return jdbcTemplate.queryForObject("SELECT phone FROM guest WHERE id = ?", String.class, guestId);
    }

    private int stayCount(long id) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM stay WHERE reservation_id = ?", Integer.class, id);
    }

    private int guestAudits(long id) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM audit_log WHERE target_type = 'GUEST' AND target_id = ? AND action = 'UPDATE'",
                Integer.class, id);
    }

    private static long longAt(ResultActions actions, String path) throws Exception {
        Number value = JsonPath.read(actions.andReturn().getResponse().getContentAsString(), path);
        return value.longValue();
    }
}
