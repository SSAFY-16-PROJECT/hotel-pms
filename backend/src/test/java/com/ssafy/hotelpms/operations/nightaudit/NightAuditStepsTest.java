package com.ssafy.hotelpms.operations.nightaudit;

import static com.ssafy.hotelpms.operations.nightaudit.NightAuditTestData.DLX;
import static com.ssafy.hotelpms.operations.nightaudit.NightAuditTestData.NIGHT_AMOUNT;
import static com.ssafy.hotelpms.operations.nightaudit.NightAuditTestData.STD;
import static com.ssafy.hotelpms.operations.nightaudit.NightAuditTestData.TODAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingReservations;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult.Failure;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult.NoShow;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult.PostingError;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult.ReconcileWarning;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult.ReconcileWarning.Kind;
import com.ssafy.hotelpms.operations.nightaudit.service.HousekeepingStep;
import com.ssafy.hotelpms.operations.nightaudit.service.NoShowStep;
import com.ssafy.hotelpms.operations.nightaudit.service.ReconcileStep;
import com.ssafy.hotelpms.operations.nightaudit.service.RoomChargeStep;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = NightAuditTestData.DATABASE)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class NightAuditStepsTest {

    @Autowired
    ReservationQueryContract reservationQueryContract;

    @Autowired
    NoShowStep noShowStep;

    @Autowired
    RoomChargeStep roomChargeStep;

    @Autowired
    HousekeepingStep housekeepingStep;

    @Autowired
    ReconcileStep reconcileStep;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    TransactionTemplate transactionTemplate;

    NightAuditTestData data;
    long actorId;

    @BeforeEach
    void setUp() {
        data = new NightAuditTestData(jdbcTemplate);
        data.reset();
        actorId = data.user("na-admin", Role.ADMIN);
    }

    @Test
    @DisplayName("노쇼: 오늘 도착만 NO_SHOW. 첫 박 위약금, 나머지 환불, 재고 반환, 배정 해제, 폴리오 닫힘")
    void noShow_settles() {
        long reservationId = data.arrival("이서준", "2026-12-06");
        data.folioItem(reservationId, "PAYMENT", "PREPAID", -2 * NIGHT_AMOUNT, "CARD", null);
        data.assign(reservationId, data.room("7101", STD), "2026-12-04", "2026-12-06");
        long tomorrow = data.reservation("내일 도착", "CONFIRMED", "2026-12-05", "2026-12-06");
        data.syncInventory("2026-12-04", "2026-12-06");

        List<NoShow> noShows = inClosing(closing -> noShowStep.apply(closing, actorId));

        assertThat(noShows).singleElement().satisfies(noShow -> {
            assertThat(noShow.reservationId()).isEqualTo(reservationId);
            assertThat(noShow.guestName()).isEqualTo("이서준");
            assertThat(noShow.penaltyAmount()).isEqualTo(NIGHT_AMOUNT);
            assertThat(noShow.refundAmount()).isEqualTo(NIGHT_AMOUNT);
        });
        assertThat(reservationStatus(reservationId)).isEqualTo("NO_SHOW");
        assertThat(reservationStatus(tomorrow)).isEqualTo("CONFIRMED");
        assertThat(jdbcTemplate.queryForList(
                "SELECT sold_count FROM inventory WHERE room_type_id = 1 ORDER BY stay_date", Integer.class))
                .containsExactly(0, 1, 0);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM room_assignment WHERE released_at IS NULL", Integer.class)).isZero();
        assertThat(folio(reservationId)).containsEntry("status", "CLOSED");
        assertThat(((Number) folio(reservationId).get("balance")).longValue()).isZero();
    }

    @Test
    @DisplayName("객실료: 투숙 중 예약마다 영업일 박 하나. 숙박일과 영업일은 마감하는 날, 작성자는 실행자")
    void roomCharge_posts() {
        long staying = data.inHouse("연박", data.room("7101", STD), "2026-12-03", "2026-12-06");
        long departing = data.inHouse("퇴실", data.room("7102", STD), "2026-12-02", "2026-12-04");

        List<PostingError> errors = inClosing(closing -> roomChargeStep.apply(closing, actorId));

        assertThat(errors).isEmpty();
        assertThat(roomCharges(staying)).singleElement().satisfies(item -> assertThat(item)
                .containsEntry("amount", NIGHT_AMOUNT)
                .containsEntry("stay_date", "2026-12-04")
                .containsEntry("business_date", "2026-12-04")
                .containsEntry("created_by", actorId));
        assertThat(roomCharges(departing)).isEmpty();
    }

    @Test
    @DisplayName("객실료: 이미 전기된 박은 건너뛰고 기록")
    void roomCharge_skipsPosted() {
        long staying = data.inHouse("연박", data.room("7101", STD), "2026-12-03", "2026-12-06");
        data.folioItem(staying, "ROOM_CHARGE", "ROOM", 90_000, null, "2026-12-04");

        List<PostingError> errors = inClosing(closing -> roomChargeStep.apply(closing, actorId));

        assertThat(errors).singleElement().satisfies(error ->
                assertThat(error.reservationId()).isEqualTo(staying));
        assertThat(roomCharges(staying)).singleElement().satisfies(item ->
                assertThat(item).containsEntry("amount", 90_000L));
    }

    @Test
    @DisplayName("객실료: 박 요금이 없으면 예약을 알려 주며 실패하고 앞선 전기도 되돌림")
    void roomCharge_missingRate() {
        long charged = data.inHouse("먼저", data.room("7101", STD), "2026-12-02", "2026-12-06");
        long missing = data.inHouse("요금 없음", data.room("7102", STD), "2026-12-03", "2026-12-06");
        jdbcTemplate.update("DELETE FROM reservation_night WHERE reservation_id = ? AND stay_date = '2026-12-04'",
                missing);

        assertThatThrownBy(() -> inClosing(closing -> roomChargeStep.apply(closing, actorId)))
                .isInstanceOfSatisfying(CustomException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(OperationsErrorCode.NA_FAILED);
                    assertThat(e.getDetail()).isInstanceOfSatisfying(Failure.class, failure -> {
                        assertThat(failure.message()).isEqualTo("객실료 요금 없음");
                        assertThat(failure.reservationId()).isEqualTo(missing);
                    });
                });
        assertThat(roomCharges(charged)).isEmpty();
    }

    @Test
    @DisplayName("연박 정비: 투숙 중 호실은 DIRTY, 새 영업일 퇴실을 뺀 호실에 STAYOVER 작업(미배정)")
    void stayover_createsTasks() {
        long stayingRoom = data.room("7101", STD);
        data.inHouse("연박", stayingRoom, "2026-12-03", "2026-12-06");
        data.inHouse("내일 퇴실", data.room("7102", STD), "2026-12-03", "2026-12-05");
        data.room("7103", STD);

        inClosing(closing -> {
            housekeepingStep.apply(closing);
            return null;
        });

        assertThat(jdbcTemplate.queryForList("SELECT hk_status FROM room ORDER BY room_no", String.class))
                .containsExactly("DIRTY", "DIRTY", "CLEAN");
        assertThat(jdbcTemplate.queryForList("""
                SELECT room_id, task_type, business_date::text, status FROM housekeeping_task
                """)).singleElement().satisfies(task -> assertThat(task)
                .containsEntry("room_id", stayingRoom)
                .containsEntry("task_type", "STAYOVER")
                .containsEntry("business_date", "2026-12-05")
                .containsEntry("status", "UNASSIGNED"));
    }

    @Test
    @DisplayName("연박 정비: 객실 변경한 투숙은 영업일 밤에 묵은 호실만")
    void stayover_movedGuest() {
        long before = data.room("7101", STD);
        long after = data.room("7102", STD);
        long reservationId = data.inHouse("옮긴 손님", before, "2026-12-03", "2026-12-06");
        jdbcTemplate.update("UPDATE room_assignment SET end_date = '2026-12-04' WHERE room_id = ?", before);
        data.assign(reservationId, after, "2026-12-04", "2026-12-06");

        inClosing(closing -> {
            housekeepingStep.apply(closing);
            return null;
        });

        assertThat(jdbcTemplate.queryForList("SELECT room_id FROM housekeeping_task", Long.class))
                .containsExactly(after);
    }

    @Test
    @DisplayName("퇴실 정비: 비어 있는 DIRTY·CLEANING 호실마다 새 영업일 미배정 작업을 만들고 옛 작업은 그대로 둠")
    void checkout_createsForDirtyRooms() {
        long assigned = dirtyRoom("7101");
        data.housekeepingTask(assigned, "CHECKOUT", "ASSIGNED");
        long unassigned = dirtyRoom("7102");
        data.housekeepingTask(unassigned, "CHECKOUT", "UNASSIGNED");
        data.housekeepingTask(data.room("7103", STD), "CHECKOUT", "UNASSIGNED");
        long skipped = dirtyRoom("7104");
        data.housekeepingTask(skipped, "CHECKOUT", "SKIPPED");
        long occupied = dirtyRoom("7105");
        data.housekeepingTask(occupied, "CHECKOUT", "ASSIGNED");
        data.inHouse("연박", occupied, "2026-12-04", "2026-12-06");
        long rejected = dirtyRoom("7106");
        data.housekeepingTask(rejected, "CHECKOUT", "DONE");
        long repaired = dirtyRoom("7107");
        data.outOfOrder(repaired, "2026-12-01", "2026-12-04");
        data.outOfOrder(dirtyRoom("7108"), "2026-12-01", "2026-12-05");
        jdbcTemplate.update("UPDATE room SET active = false WHERE id = ?", dirtyRoom("7109"));
        long cleaning = dirtyRoom("7110");
        data.housekeepingTask(cleaning, "CHECKOUT", "UNASSIGNED");
        jdbcTemplate.update("UPDATE room SET hk_status = 'CLEANING' WHERE id = ?", cleaning);

        inClosing(closing -> {
            housekeepingStep.apply(closing);
            return null;
        });

        assertThat(jdbcTemplate.queryForList("""
                SELECT room_id, task_type || ' ' || status AS task FROM housekeeping_task
                WHERE business_date = '2026-12-05' ORDER BY room_id
                """)).containsExactly(
                Map.of("room_id", assigned, "task", "CHECKOUT UNASSIGNED"),
                Map.of("room_id", unassigned, "task", "CHECKOUT UNASSIGNED"),
                Map.of("room_id", skipped, "task", "CHECKOUT UNASSIGNED"),
                Map.of("room_id", occupied, "task", "STAYOVER UNASSIGNED"),
                Map.of("room_id", rejected, "task", "CHECKOUT UNASSIGNED"),
                Map.of("room_id", repaired, "task", "CHECKOUT UNASSIGNED"),
                Map.of("room_id", cleaning, "task", "CHECKOUT UNASSIGNED"));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM housekeeping_task WHERE room_id = ? AND business_date = '2026-12-04'
                """, String.class, assigned)).isEqualTo("ASSIGNED");
    }

    @Test
    @DisplayName("퇴실 정비: 진행 중인 청소가 있으면 O066으로 멈춤")
    void housekeeping_rejectsInProgress() {
        data.housekeepingTask(data.room("7101", STD), "CHECKOUT", "IN_PROGRESS");

        assertThatThrownBy(() -> inClosing(closing -> {
            housekeepingStep.apply(closing);
            return null;
        })).isInstanceOfSatisfying(CustomException.class, e ->
                assertThat(e.getErrorCode()).isEqualTo(OperationsErrorCode.NA_PRECHECK_CHANGED));
    }

    @Test
    @DisplayName("대조: 예약·고장과 재고가 맞으면 경고 없음, 다르면 날짜·타입별 경고")
    void reconcile_warns() {
        data.inHouse("연박", data.room("7101", STD), "2026-12-03", "2026-12-06");
        data.arrival("오늘 도착", "2026-12-05");
        data.outOfOrder(data.room("7102", STD), "2026-12-01", "2026-12-05");
        data.outOfOrder(data.room("7301", DLX), "2026-12-05", "2026-12-06");
        data.syncInventory("2026-12-04", "2026-12-08");
        assertThat(reconcileStep.check(TODAY)).isEmpty();

        jdbcTemplate.update("UPDATE inventory SET sold_count = 2 WHERE room_type_id = 1 AND stay_date = '2026-12-05'");
        jdbcTemplate.update("""
                UPDATE inventory SET out_of_order_count = 0 WHERE room_type_id = 3 AND stay_date = '2026-12-06'
                """);

        assertThat(reconcileStep.check(TODAY)).containsExactlyInAnyOrder(
                new ReconcileWarning(Kind.SOLD_COUNT, "STD", TODAY.plusDays(1), 1, 2),
                new ReconcileWarning(Kind.OUT_OF_ORDER_COUNT, "DLX", TODAY.plusDays(2), 1, 0));
    }

    private long dirtyRoom(String roomNo) {
        long roomId = data.room(roomNo, STD);
        jdbcTemplate.update("UPDATE room SET hk_status = 'DIRTY' WHERE id = ?", roomId);
        return roomId;
    }

    private <T> T inClosing(Function<ClosingReservations, T> step) {
        return transactionTemplate.execute(status -> step.apply(
                ClosingReservations.of(TODAY, reservationQueryContract.findFrontDesk(TODAY))));
    }

    private String reservationStatus(long reservationId) {
        return jdbcTemplate.queryForObject("SELECT status FROM reservation WHERE id = ?", String.class,
                reservationId);
    }

    private Map<String, Object> folio(long reservationId) {
        return jdbcTemplate.queryForMap("""
                SELECT f.status, sum(i.amount) AS balance
                FROM folio f JOIN folio_item i ON i.folio_id = f.id
                WHERE f.reservation_id = ? GROUP BY f.id
                """, reservationId);
    }

    private List<Map<String, Object>> roomCharges(long reservationId) {
        return jdbcTemplate.queryForList("""
                SELECT i.amount, i.stay_date::text, i.business_date::text, i.created_by
                FROM folio_item i JOIN folio f ON f.id = i.folio_id
                WHERE f.reservation_id = ? AND i.item_type = 'ROOM_CHARGE'
                """, reservationId);
    }
}
