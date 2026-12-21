package com.ssafy.hotelpms.sales.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.Availability;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ChannelSales;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.OverbookingCase;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ReservationItem;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ReservationPage;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ReservationSearch;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.StopSell;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.lang.reflect.RecordComponent;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SalesQueryContractTest {

    private static final LocalDate JUL1 = LocalDate.parse("2027-07-01");
    private static final LocalDate JUL2 = LocalDate.parse("2027-07-02");
    private static final LocalDate JUL4 = LocalDate.parse("2027-07-04");
    private static final LocalDate JUL5 = LocalDate.parse("2027-07-05");
    private static final LocalDate JUL6 = LocalDate.parse("2027-07-06");
    private static final LocalDate JUL7 = LocalDate.parse("2027-07-07");
    private static final LocalDate JUL8 = LocalDate.parse("2027-07-08");
    private static final LocalDate JUL10 = LocalDate.parse("2027-07-10");
    private static final Set<String> TEST_TYPES = Set.of("STD", "SUP");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    JsonMapper jsonMapper;

    @Autowired
    SalesContractService contract;

    ReservationTestData data;
    MockHttpSession admin;

    @BeforeEach
    void setUp() {
        data = new ReservationTestData(jdbcTemplate, mockMvc, jsonMapper, "2027-07-01", "2027-07-10");
        admin = data.base.login("sales-query", Role.ADMIN);
        data.prepare(100_000);
    }

    @AfterEach
    void tearDown() {
        data.clear();
    }

    @Test
    @DisplayName("예약 검색: 도착일 기간, 상태 여러 개, 출처, 타입, 게스트 조건과 정렬")
    void searchReservations_conditions() throws Exception {
        long first = data.create(admin, "2027-07-01", "2027-07-02", ReservationTestData.nextPhone());
        long second = data.create(admin, "2027-07-02", "2027-07-03", ReservationTestData.nextPhone());
        long cancelled = data.create(admin, "2027-07-01", "2027-07-02", ReservationTestData.nextPhone());
        long ota = data.create(admin, "2027-07-01", "2027-07-02", ReservationTestData.nextPhone());
        long later = data.create(admin, "2027-07-03", "2027-07-04", ReservationTestData.nextPhone());
        cancel(cancelled);
        toOta(ota, "SQ-OTA-1");

        ReservationPage page = contract.searchReservations(new ReservationSearch(
                JUL1, JUL2, List.of("CONFIRMED", "CANCELLED"), "FRONT", null, null, null));
        assertThat(ids(page)).containsExactly(first, cancelled, second);
        assertThat(page.totalCount()).isEqualTo(3);
        assertThat(ids(page)).doesNotContain(ota, later);

        assertThat(ids(contract.searchReservations(new ReservationSearch(
                JUL1, JUL2, List.of(), null, null, null, null)))).containsExactly(first, cancelled, ota, second);
        assertThat(contract.searchReservations(new ReservationSearch(
                JUL1, JUL2, List.of(), null, "SUP", null, null)).items()).isEmpty();

        long guestId = guestOf(first);
        assertThat(ids(contract.searchReservations(new ReservationSearch(
                JUL1, JUL2, null, null, null, guestId, null)))).containsExactly(first);
    }

    @Test
    @DisplayName("예약 검색: 예약번호만 주면 기간을 보지 않고 그 예약, 없는 번호면 0건")
    void searchReservations_byReservationNo() throws Exception {
        long id = data.create(admin, "2027-07-03", "2027-07-04", ReservationTestData.nextPhone());
        String reservationNo = jdbcTemplate.queryForObject(
                "SELECT reservation_no FROM reservation WHERE id = ?", String.class, id);

        ReservationPage page = contract.searchReservations(new ReservationSearch(
                JUL1, JUL1, List.of("CANCELLED"), null, null, null, reservationNo));
        assertThat(ids(page)).containsExactly(id);
        ReservationItem item = page.items().getFirst();
        assertThat(item.status()).isEqualTo("CONFIRMED");
        assertThat(item.source()).isEqualTo("FRONT");
        assertThat(item.roomTypeCode()).isEqualTo("STD");

        ReservationPage none = contract.searchReservations(new ReservationSearch(
                null, null, null, null, null, null, "NOPE-0000"));
        assertThat(none.totalCount()).isZero();
        assertThat(none.items()).isEmpty();
    }

    @Test
    @DisplayName("예약 검색: 101건이면 앞 100건만 주고 전체 건수는 101")
    void searchReservations_cap() throws Exception {
        long source = data.create(admin, "2027-07-08", "2027-07-09", ReservationTestData.nextPhone());
        jdbcTemplate.update("""
                INSERT INTO reservation (reservation_no, guest_id, booked_guest_name, booked_room_type_id,
                                         room_type_id, rate_plan_id, check_in_date, check_out_date, adults,
                                         children, source, cancel_policy, free_cancel_days, total_amount,
                                         status, created_at)
                SELECT 'SQ-CAP-' || g, guest_id, booked_guest_name, booked_room_type_id, room_type_id,
                       rate_plan_id, check_in_date, check_out_date, adults, children, source, cancel_policy,
                       free_cancel_days, total_amount, status, now()
                FROM reservation, generate_series(1, 100) g
                WHERE id = ?
                """, source);

        ReservationPage page = contract.searchReservations(new ReservationSearch(
                JUL8, JUL8, List.of(), null, null, null, null));
        assertThat(page.totalCount()).isEqualTo(101);
        assertThat(page.items()).hasSize(100);
    }

    @Test
    @DisplayName("기간이 1년을 넘으면 S008, 예약번호 없이 시작 날짜가 없으면 C002")
    void range_rejected() {
        LocalDate tooFar = JUL1.plusYears(1).plusDays(1);
        assertCode(() -> contract.searchReservations(new ReservationSearch(
                JUL1, tooFar, List.of(), null, null, null, null)), "S008");
        assertCode(() -> contract.findAvailability(JUL1, tooFar), "S008");
        assertCode(() -> contract.findChannelSales(JUL1, tooFar), "S008");
        assertCode(() -> contract.findStopSells(JUL1, tooFar), "S008");

        assertCode(() -> contract.searchReservations(new ReservationSearch(
                null, JUL2, List.of(), null, null, null, null)), "C002");
        assertCode(() -> contract.findAvailability(JUL2, JUL1), "C002");
    }

    @Test
    @DisplayName("결과 칸에 이름, 연락처, OTA 예약번호가 없다")
    void reservationItem_hasNoPersonalFields() {
        List<String> fields = Arrays.stream(ReservationItem.class.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();
        assertThat(fields).doesNotContain("bookedGuestName", "guestName", "phone", "email", "otaReservationNo");
    }

    @Test
    @DisplayName("채널 매출: 취소와 노쇼는 빠지고, 예약 없는 출처도 0으로 나온다")
    void channelSales() throws Exception {
        long front = data.create(admin, "2027-07-05", "2027-07-06", ReservationTestData.nextPhone());
        long cancelled = data.create(admin, "2027-07-05", "2027-07-06", ReservationTestData.nextPhone());
        long ota = data.create(admin, "2027-07-05", "2027-07-06", ReservationTestData.nextPhone());
        long noShow = data.create(admin, "2027-07-05", "2027-07-06", ReservationTestData.nextPhone());
        cancel(cancelled);
        toOta(ota, "SQ-OTA-2");
        toOta(noShow, "SQ-OTA-3");
        jdbcTemplate.update("UPDATE reservation SET status = 'NO_SHOW' WHERE id = ?", noShow);

        assertThat(contract.findChannelSales(JUL5, JUL5)).containsExactly(
                new ChannelSales("FRONT", 1, totalOf(front)),
                new ChannelSales("MOCK_OTA", 1, totalOf(ota)));
        assertThat(contract.findChannelSales(JUL10, JUL10)).containsExactly(
                new ChannelSales("FRONT", 0, 0),
                new ChannelSales("MOCK_OTA", 0, 0));
    }

    @Test
    @DisplayName("가용성: 고장 1실이 있는 날은 전체 객실과 남은 객실이 1씩 준다")
    void availability_outOfOrder() {
        jdbcTemplate.update("UPDATE inventory SET out_of_order_count = 1 WHERE room_type_id = ? AND stay_date = ?",
                data.stdId, JUL6);

        List<Availability> result = contract.findAvailability(JUL6, JUL7).stream()
                .filter(row -> TEST_TYPES.contains(row.roomTypeCode()))
                .toList();
        assertThat(result).containsExactly(
                new Availability(JUL6, "STD", 39, 30, 9),
                new Availability(JUL6, "SUP", 40, 30, 10),
                new Availability(JUL7, "STD", 40, 30, 10),
                new Availability(JUL7, "SUP", 40, 30, 10));
    }

    @Test
    @DisplayName("판매 중지: 켠 날짜와 타입만 나온다")
    void stopSells() {
        jdbcTemplate.update("UPDATE inventory SET stop_sell = true WHERE room_type_id = ? AND stay_date = ?",
                data.supId, JUL4);

        assertThat(contract.findStopSells(JUL1, JUL10).stream()
                .filter(row -> TEST_TYPES.contains(row.roomTypeCode())))
                .containsExactly(new StopSell(JUL4, "SUP"));
    }

    @Test
    @DisplayName("열린 오버부킹: OPEN 건만 나온다")
    void openOverbookings() {
        Long open = jdbcTemplate.queryForObject("""
                INSERT INTO overbooking_case (room_type_id, stay_date, over_count, over_limit, status, created_at)
                VALUES (?, ?, 2, false, 'OPEN', now()) RETURNING id
                """, Long.class, data.stdId, JUL7);
        Long resolved = jdbcTemplate.queryForObject("""
                INSERT INTO overbooking_case (room_type_id, stay_date, over_count, over_limit, status, created_at,
                                              resolved_at)
                VALUES (?, ?, 0, false, 'RESOLVED', now(), now()) RETURNING id
                """, Long.class, data.supId, JUL7);
        try {
            List<OverbookingCase> cases = contract.findOpenOverbookings();
            assertThat(cases).contains(new OverbookingCase(open, JUL7, "STD", 2, "OPEN"));
            assertThat(cases).extracting(OverbookingCase::caseId).doesNotContain(resolved);
        } finally {
            jdbcTemplate.update("DELETE FROM overbooking_case WHERE id IN (?, ?)", open, resolved);
        }
    }

    private void cancel(long id) {
        jdbcTemplate.update("""
                UPDATE reservation SET status = 'CANCELLED', cancelled_at = now(), cancel_reason = 'test'
                WHERE id = ?
                """, id);
    }

    private void toOta(long id, String otaNo) {
        jdbcTemplate.update("""
                UPDATE reservation SET source = 'MOCK_OTA', booking_route = NULL, ota_reservation_no = ?,
                                       ota_revision = 1, commission_amount = 0
                WHERE id = ?
                """, otaNo, id);
    }

    private long guestOf(long id) {
        return jdbcTemplate.queryForObject("SELECT guest_id FROM reservation WHERE id = ?", Long.class, id);
    }

    private long totalOf(long id) {
        return jdbcTemplate.queryForObject("SELECT total_amount FROM reservation WHERE id = ?", Long.class, id);
    }

    private static List<Long> ids(ReservationPage page) {
        return page.items().stream().map(ReservationItem::reservationId).toList();
    }

    private static void assertCode(Runnable action, String code) {
        List<CustomException> caught = new ArrayList<>();
        assertThatThrownBy(action::run).isInstanceOfSatisfying(CustomException.class, caught::add);
        assertThat(caught.getFirst().getErrorCode().getCode()).isEqualTo(code);
    }
}
