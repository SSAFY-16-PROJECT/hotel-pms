package com.ssafy.hotelpms.sales.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.OutOfOrderCommand;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCount;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCountCommand;
import com.ssafy.hotelpms.contract.reservation.NightRateContract.NightRate;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.DepartEarlyCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.ExtendStayCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.RevertUpgradeCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.TouchCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.UpgradeCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.GuestStayCount;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.NoShowPreview;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract.CheckInCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract.CheckOutCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract.NoShowCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract.NoShowResult;
import com.ssafy.hotelpms.contract.reservation.ReservationSummary;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
class SalesContractTest {

    private static final LocalDate DAY1 = LocalDate.parse("2027-06-01");
    private static final LocalDate DAY2 = LocalDate.parse("2027-06-02");
    private static final LocalDate DAY3 = LocalDate.parse("2027-06-03");
    private static final LocalDate DAY4 = LocalDate.parse("2027-06-04");
    private static final LocalDate DAY5 = LocalDate.parse("2027-06-05");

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
    long adminId;
    long systemId;

    @BeforeEach
    void setUp() {
        data = new ReservationTestData(jdbcTemplate, mockMvc, jsonMapper, "2027-06-01", "2027-06-10");
        admin = data.base.login("sales-contract", Role.ADMIN);
        adminId = data.base.userId("sales-contract");
        jdbcTemplate.update("""
                INSERT INTO app_user (login_id, password_hash, name, role, active)
                VALUES ('sales-contract-system', NULL, '시스템', 'SYSTEM', true) ON CONFLICT (login_id) DO NOTHING
                """);
        systemId = data.base.userId("sales-contract-system");
        data.prepare(100_000);
        jdbcTemplate.update("""
                UPDATE reservation SET status = 'CANCELLED', cancelled_at = now(), cancel_reason = 'test'
                WHERE check_in_date BETWEEN DATE '2027-06-01' AND DATE '2027-06-10' AND status <> 'CANCELLED'
                """);
    }

    @AfterEach
    void tearDown() {
        data.clear();
    }

    @Test
    @DisplayName("조회 계약: 예약, 프론트 목록, 머무는 예약, 게스트별, 투숙 횟수, 박별 요금, 도착")
    void queries() throws Exception {
        long first = data.create(admin, "2027-06-01", "2027-06-03", ReservationTestData.nextPhone());
        long second = data.create(admin, "2027-06-02", "2027-06-03", ReservationTestData.nextPhone());

        ReservationView view = contract.findReservations(List.of(first)).getFirst();
        assertThat(view.status()).isEqualTo("CONFIRMED");
        assertThat(view.source()).isEqualTo("FRONT");
        assertThat(view.ratePlanCode()).isEqualTo("RT_FLEX");
        assertThat(view.bookedGuestName()).isEqualTo("관리테스트");
        assertThat(view.totalAmount()).isEqualTo(101_000 + 102_000);
        assertThat(view.version()).isZero();

        assertThat(ids(contract.findFrontDesk(DAY1))).contains(first).doesNotContain(second);
        assertThat(ids(contract.findStaying(DAY2, DAY2))).contains(first, second);
        assertThat(ids(contract.findStaying(DAY3, DAY3))).doesNotContain(first, second);
        assertThat(ids(contract.findByGuest(view.guestId()))).containsExactly(first);
        assertThat(contract.findArrivals(DAY1)).extracting(arrival -> arrival.reservationId()).contains(first);

        assertThat(contract.findNightRates(first)).containsExactly(
                new NightRate(DAY1, 101_000), new NightRate(DAY2, 102_000));
        assertThat(contract.findNightRates(List.of(first, second, -1L))).containsOnlyKeys(first, second);

        contract.checkIn(new CheckInCommand(first, DAY1, adminId, 0, null));
        contract.checkOut(new CheckOutCommand(first, DAY3, adminId, null));
        List<GuestStayCount> counts = contract.countStays(List.of(view.guestId()));
        assertThat(counts).containsExactly(new GuestStayCount(view.guestId(), 1, DAY1));
    }

    @Test
    @DisplayName("체크인, 체크아웃: 상태와 버전, 실제 투숙객, 날짜와 버전 거부, 감사 로그")
    void checkInAndOut() throws Exception {
        long id = data.create(admin, "2027-06-01", "2027-06-03", ReservationTestData.nextPhone());
        long otherGuest = data.create(admin, "2027-06-05", "2027-06-06", ReservationTestData.nextPhone());
        long otherGuestId = contract.findReservations(List.of(otherGuest)).getFirst().guestId();

        assertCode(() -> contract.checkIn(new CheckInCommand(id, DAY2, adminId, 0, null)), "S002");
        assertCode(() -> contract.checkIn(new CheckInCommand(id, DAY1, adminId, 5, null)), "C004");
        assertCode(() -> contract.checkOut(new CheckOutCommand(id, DAY3, adminId, 0)), "S001");

        ReservationSummary checkedIn = contract.checkIn(new CheckInCommand(id, DAY1, adminId, 0, otherGuestId));
        assertThat(checkedIn.status()).isEqualTo("IN_HOUSE");
        assertThat(checkedIn.version()).isEqualTo(1);
        assertThat(checkedIn.guestId()).isEqualTo(otherGuestId);

        assertCode(() -> contract.checkOut(new CheckOutCommand(id, DAY2, adminId, 1)), "S002");
        ReservationSummary checkedOut = contract.checkOut(new CheckOutCommand(id, DAY3, adminId, 1));
        assertThat(checkedOut.status()).isEqualTo("CHECKED_OUT");
        assertThat(checkedOut.version()).isEqualTo(2);

        assertThat(jdbcTemplate.queryForList("""
                SELECT action FROM audit_log WHERE target_type = 'RESERVATION' AND target_id = ? ORDER BY id
                """, String.class, id)).containsExactly("CREATE", "STATUS_CHANGE", "UPDATE", "STATUS_CHANGE");
    }

    @Test
    @DisplayName("노쇼: 재고 반환, 첫 박 위약금과 나머지 환불, 폴리오 닫힘, SYSTEM 감사 로그")
    void markNoShow() throws Exception {
        long id = data.create(admin, "2027-06-01", "2027-06-03", ReservationTestData.nextPhone());
        assertThat(data.soldCount("2027-06-01")).isEqualTo(31);

        assertCode(() -> contract.markNoShow(new NoShowCommand(id, DAY2, systemId)), "S002");
        assertCode(() -> contract.previewNoShow(id, DAY2), "S002");
        assertThat(contract.previewNoShow(id, DAY1)).isEqualTo(new NoShowPreview(id, 101_000, 102_000));
        assertThat(contract.findReservations(List.of(id)).getFirst().status()).isEqualTo("CONFIRMED");

        NoShowResult result = contract.markNoShow(new NoShowCommand(id, DAY1, systemId));

        assertThat(result.reservation().status()).isEqualTo("NO_SHOW");
        assertThat(result.penaltyAmount()).isEqualTo(101_000);
        assertThat(result.refundAmount()).isEqualTo(102_000);
        assertThat(data.soldCount("2027-06-01")).isEqualTo(30);
        assertThat(data.soldCount("2027-06-02")).isEqualTo(30);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM folio WHERE reservation_id = ?", String.class,
                id)).isEqualTo("CLOSED");
        assertThat(jdbcTemplate.queryForList("""
                SELECT fi.code FROM folio_item fi JOIN folio f ON f.id = fi.folio_id
                WHERE f.reservation_id = ? ORDER BY fi.id
                """, String.class, id)).containsExactly("PREPAID", "NO_SHOW_FEE", "REFUND");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT actor_type FROM audit_log WHERE target_type = 'RESERVATION' AND target_id = ?
                ORDER BY id DESC LIMIT 1
                """, String.class, id)).isEqualTo("SYSTEM");
    }

    @Test
    @DisplayName("업그레이드와 되돌리기: 재고 이동, 처음 예약한 타입 유지, 상위 타입 아님, 매진, 버전만 올리기")
    void upgradeAndRevert() throws Exception {
        long id = data.create(admin, "2027-06-01", "2027-06-03", ReservationTestData.nextPhone());

        assertCode(() -> contract.upgrade(new UpgradeCommand(id, data.stdId, DAY1, adminId, 0)), "S005");
        jdbcTemplate.update("UPDATE inventory SET sold_count = room_count WHERE room_type_id = ? AND stay_date = ?",
                data.supId, DAY2);
        CustomException soldOut = catchCustom(
                () -> contract.upgrade(new UpgradeCommand(id, data.supId, DAY1, adminId, 0)));
        assertThat(soldOut.getErrorCode().getCode()).isEqualTo("S003");
        assertThat(soldOut.getDetail()).isEqualTo(Map.of("dates", List.of(DAY2)));
        assertThat(data.soldCount("2027-06-01")).isEqualTo(31);
        jdbcTemplate.update("UPDATE inventory SET sold_count = 30 WHERE room_type_id = ? AND stay_date = ?",
                data.supId, DAY2);

        ReservationSummary upgraded = contract.upgrade(new UpgradeCommand(id, data.supId, DAY1, adminId, 0));
        assertThat(upgraded.roomTypeId()).isEqualTo(data.supId);
        assertThat(upgraded.bookedRoomTypeId()).isEqualTo(data.stdId);
        assertThat(upgraded.version()).isEqualTo(1);
        assertThat(data.soldCount("2027-06-01")).isEqualTo(30);
        assertThat(data.soldCount(data.supId, "2027-06-01")).isEqualTo(31);
        assertThat(data.soldCount(data.supId, "2027-06-02")).isEqualTo(31);
        assertThat(contract.findReservations(List.of(id)).getFirst().totalAmount()).isEqualTo(203_000);

        ReservationSummary reverted = contract.revertUpgrade(new RevertUpgradeCommand(id, DAY1, adminId, 1));
        assertThat(reverted.roomTypeId()).isEqualTo(data.stdId);
        assertThat(data.soldCount("2027-06-02")).isEqualTo(31);
        assertThat(data.soldCount(data.supId, "2027-06-02")).isEqualTo(30);
        assertCode(() -> contract.revertUpgrade(new RevertUpgradeCommand(id, DAY1, adminId, 2)), "S001");

        ReservationSummary touched = contract.touchForAssignment(new TouchCommand(id, DAY1, adminId, 2));
        assertThat(touched.version()).isEqualTo(3);
        assertCode(() -> contract.touchForAssignment(new TouchCommand(id, DAY1, adminId, 2)), "C004");
    }

    @Test
    @DisplayName("투숙 중 업그레이드는 남은 박만 재고를 옮긴다")
    void upgradeInHouse_movesRemainingNights() throws Exception {
        long id = data.create(admin, "2027-06-01", "2027-06-04", ReservationTestData.nextPhone());
        contract.checkIn(new CheckInCommand(id, DAY1, adminId, 0, null));

        contract.upgrade(new UpgradeCommand(id, data.supId, DAY2, adminId, 1));

        assertThat(data.soldCount("2027-06-01")).isEqualTo(31);
        assertThat(data.soldCount("2027-06-02")).isEqualTo(30);
        assertThat(data.soldCount(data.supId, "2027-06-01")).isEqualTo(30);
        assertThat(data.soldCount(data.supId, "2027-06-03")).isEqualTo(31);
    }

    @Test
    @DisplayName("연장과 조기 퇴실: 박별 요금, 재고, 총액, 체크아웃일, OTA 연장 거부")
    void extendAndDepartEarly() throws Exception {
        long id = data.create(admin, "2027-06-01", "2027-06-03", ReservationTestData.nextPhone());
        assertCode(() -> contract.extendStay(new ExtendStayCommand(id, DAY4, DAY1, adminId, 0)), "S001");
        contract.checkIn(new CheckInCommand(id, DAY1, adminId, 0, null));

        ReservationSummary extended = contract.extendStay(new ExtendStayCommand(id, DAY5, DAY2, adminId, 1));
        assertThat(extended.checkOutDate()).isEqualTo(DAY5);
        assertThat(data.soldCount("2027-06-03")).isEqualTo(31);
        assertThat(data.soldCount("2027-06-04")).isEqualTo(31);
        assertThat(contract.findNightRates(id)).extracting(NightRate::roomAmount)
                .containsExactly(101_000L, 102_000L, 103_000L, 104_000L);
        assertThat(contract.findReservations(List.of(id)).getFirst().totalAmount()).isEqualTo(410_000);

        ReservationSummary shortened = contract.departEarly(new DepartEarlyCommand(id, DAY3, adminId, 2));
        assertThat(shortened.checkOutDate()).isEqualTo(DAY3);
        assertThat(data.soldCount("2027-06-03")).isEqualTo(30);
        assertThat(data.soldCount("2027-06-04")).isEqualTo(30);
        assertThat(contract.findNightRates(id)).hasSize(2);
        assertThat(contract.findReservations(List.of(id)).getFirst().totalAmount()).isEqualTo(203_000);
        assertCode(() -> contract.departEarly(new DepartEarlyCommand(id, DAY3, adminId, 3)), "S002");

        jdbcTemplate.update("""
                UPDATE reservation SET source = 'MOCK_OTA', booking_route = NULL, ota_reservation_no = ?,
                                       ota_revision = 1, commission_amount = 0
                WHERE id = ?
                """, "SL-TEST-" + id, id);
        assertCode(() -> contract.extendStay(new ExtendStayCommand(id, DAY4, DAY2, adminId, 3)), "S006");
    }

    @Test
    @DisplayName("객실 수 계약: 고장 반영과 해제, 객실 수 바꾸기, 팔린 날은 줄이기 거부")
    void roomCounts() {
        contract.reduceForOutOfOrder(new OutOfOrderCommand(data.stdId, DAY1, DAY2, adminId));
        assertThat(contract.findCounts(data.stdId, DAY1, DAY3)).extracting(RoomCount::outOfOrderCount)
                .containsExactly(1, 1, 0);
        contract.restoreForOutOfOrder(new OutOfOrderCommand(data.stdId, DAY2, DAY2, adminId));
        assertThat(contract.findCounts(data.stdId, DAY1, DAY2)).extracting(RoomCount::outOfOrderCount)
                .containsExactly(1, 0);

        contract.changeRoomCount(new RoomCountCommand(data.stdId, 1, DAY3, adminId));
        assertThat(contract.findCounts(data.stdId, DAY2, DAY3)).extracting(RoomCount::roomCount)
                .containsExactly(40, 41);

        jdbcTemplate.update("UPDATE inventory SET sold_count = 41 WHERE room_type_id = ? AND stay_date = ?",
                data.stdId, DAY5);
        CustomException soldOut = catchCustom(
                () -> contract.changeRoomCount(new RoomCountCommand(data.stdId, -1, DAY3, adminId)));
        assertThat(soldOut.getErrorCode().getCode()).isEqualTo("S004");
        assertThat(soldOut.getMessage()).isEqualTo("6/5 STD가 모두 팔려 바꿀 수 없습니다");
        assertThat(soldOut.getDetail()).isEqualTo(Map.of("roomTypeCode", "STD", "dates", List.of(DAY5)));
        assertThat(contract.findCounts(data.stdId, DAY5, DAY5).getFirst().roomCount()).isEqualTo(41);
    }

    @Test
    @DisplayName("동시 업그레이드: 상위 타입 마지막 1실에 두 예약이면 하나만 성공")
    void upgrade_concurrentLastRoom() throws Exception {
        long first = data.create(admin, "2027-06-01", "2027-06-02", ReservationTestData.nextPhone());
        long second = data.create(admin, "2027-06-01", "2027-06-02", ReservationTestData.nextPhone());
        jdbcTemplate.update("UPDATE inventory SET sold_count = room_count - 1 WHERE room_type_id = ? AND stay_date = ?",
                data.supId, DAY1);

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        List<Future<String>> results = new ArrayList<>();
        for (long id : new long[] {first, second}) {
            Callable<String> task = () -> {
                start.await();
                try {
                    contract.upgrade(new UpgradeCommand(id, data.supId, DAY1, adminId, 0));
                    return "OK";
                } catch (CustomException e) {
                    return e.getErrorCode().getCode();
                }
            };
            results.add(executor.submit(task));
        }
        start.countDown();
        List<String> codes = new ArrayList<>();
        for (Future<String> result : results) {
            codes.add(result.get());
        }
        executor.shutdown();

        assertThat(codes).containsExactlyInAnyOrder("OK", "S003");
        assertThat(data.soldCount(data.supId, "2027-06-01")).isEqualTo(40);
        assertThat(data.soldCount("2027-06-01")).isEqualTo(31);
    }

    private static List<Long> ids(List<ReservationView> views) {
        return views.stream().map(ReservationView::reservationId).toList();
    }

    private static void assertCode(Runnable action, String code) {
        assertThat(catchCustom(action).getErrorCode().getCode()).isEqualTo(code);
    }

    private static CustomException catchCustom(Runnable action) {
        List<CustomException> caught = new ArrayList<>();
        assertThatThrownBy(action::run).isInstanceOfSatisfying(CustomException.class, caught::add);
        return caught.getFirst();
    }
}
