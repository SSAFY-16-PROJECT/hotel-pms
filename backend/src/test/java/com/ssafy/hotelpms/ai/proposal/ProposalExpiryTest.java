package com.ssafy.hotelpms.ai.proposal;

import static com.ssafy.hotelpms.ai.proposal.ProposalTestData.STD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.ai.proposal.ProposalTestData.Proposal;
import com.ssafy.hotelpms.ai.proposal.service.ProposalExpiryService;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ProposalExpiryTest {

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    ProposalExpiryService expiryService;

    @Autowired
    TransactionTemplate transactionTemplate;

    @MockitoSpyBean
    SalesContractService salesContract;

    ProposalTestData data;
    Map<Long, ReservationView> views;
    long guestId;
    long reservationId;

    @BeforeEach
    void setUp() {
        data = new ProposalTestData(jdbcTemplate);
        data.resetBase();
        views = new ConcurrentHashMap<>();
        doAnswer(invocation -> ((Collection<?>) invocation.getArgument(0)).stream()
                .map(views::get)
                .filter(Objects::nonNull)
                .toList())
                .when(salesContract).findReservations(anyCollection());
        guestId = data.guest("박지훈");
        reservationId = reservation(3);
    }

    @Test
    @DisplayName("예약 버전이 그대로면 PROPOSED 유지, 바뀌면 EXPIRED")
    void expireStale_reservationVersion() {
        long same = data.proposal(Proposal.roomAssign(reservationId, 3));
        long other = reservation(5);
        long changed = data.proposal(Proposal.roomAssign(other, 4));

        int expired = expiryService.expireStale();

        assertThat(expired).isEqualTo(1);
        assertThat(data.status(same)).isEqualTo("PROPOSED");
        assertThat(data.status(changed)).isEqualTo("EXPIRED");
    }

    @Test
    @DisplayName("대상 예약을 읽지 못하면(계약 stub) 만료하지 않음")
    void expireStale_unreadableReservation() {
        long unknown = data.reservation(guestId, STD, "2026-12-04", "2026-12-06");
        long proposalId = data.proposal(Proposal.roomAssign(unknown, 0));

        expiryService.expireStale();

        assertThat(data.status(proposalId)).isEqualTo("PROPOSED");
    }

    @Test
    @DisplayName("expires_at이 지났거나 대상 영업일이 지난 제안은 EXPIRED. 버전 없는 대상(호실)은 버전을 보지 않음")
    void expireStale_deadlineAndBusinessDate() {
        long roomId = data.room("6101", STD, "CLEAN");
        long pastDeadline = data.proposal(Proposal.of("OUT_OF_ORDER", "ROOM", roomId, null)
                .source("AI-3").expiresAt("2020-01-01T00:00:00+09:00"));
        long futureDeadline = data.proposal(Proposal.of("ROOM_MOVE", "RESERVATION", reservationId, 3)
                .source("AI-3").expiresAt("2099-01-01T00:00:00+09:00"));
        long other = reservation(0);
        long pastDate = data.proposal(Proposal.roomAssign(other, 0).businessDate("2026-12-03"));

        expiryService.expireStale();

        assertThat(data.status(pastDeadline)).isEqualTo("EXPIRED");
        assertThat(data.status(futureDeadline)).isEqualTo("PROPOSED");
        assertThat(data.status(pastDate)).isEqualTo("EXPIRED");
    }

    @Test
    @DisplayName("청소 작업 버전이 바뀌면 EXPIRED")
    void expireStale_taskVersion() {
        long roomId = data.room("6102", STD, "DIRTY");
        long sameTask = data.task(roomId, "UNASSIGNED", 0);
        long roomId2 = data.room("6103", STD, "DIRTY");
        long changedTask = data.task(roomId2, "UNASSIGNED", 2);
        long same = data.proposal(Proposal.of("HK_ASSIGN", "HOUSEKEEPING_TASK", sameTask, 0).source("AI-2"));
        long changed = data.proposal(Proposal.of("HK_ASSIGN", "HOUSEKEEPING_TASK", changedTask, 1).source("AI-2"));

        expiryService.expireStale();

        assertThat(data.status(same)).isEqualTo("PROPOSED");
        assertThat(data.status(changed)).isEqualTo("EXPIRED");
    }

    @Test
    @DisplayName("한 건 만료 검사: 걸리면 true와 EXPIRED, 이미 처리된 제안은 건드리지 않음")
    void expireIfStale() {
        long stale = data.proposal(Proposal.roomAssign(reservationId, 1));
        long other = reservation(0);
        long applied = data.proposal(Proposal.roomAssign(other, 9).status("APPLIED"));

        assertThat(expiryService.expireIfStale(stale)).isTrue();
        assertThat(expiryService.expireIfStale(applied)).isFalse();
        assertThat(expiryService.expireIfStale(-1)).isFalse();

        assertThat(data.status(stale)).isEqualTo("EXPIRED");
        assertThat(data.status(applied)).isEqualTo("APPLIED");
    }

    @Test
    @DisplayName("일 마감: 마감하는 영업일까지가 대상인 PROPOSED만 EXPIRED, 트랜잭션 밖에서는 부를 수 없음")
    void expireForNightAudit() {
        long today = data.proposal(Proposal.roomAssign(reservationId, 3));
        long tomorrowReservation = reservation(0);
        long tomorrow = data.proposal(Proposal.roomAssign(tomorrowReservation, 0).businessDate("2026-12-05"));
        long rejectedReservation = reservation(0);
        long rejected = data.proposal(Proposal.roomAssign(rejectedReservation, 0).status("REJECTED"));

        Integer expired = transactionTemplate.execute(
                status -> expiryService.expireForNightAudit(LocalDate.parse("2026-12-04")));

        assertThat(expired).isEqualTo(1);
        assertThat(data.status(today)).isEqualTo("EXPIRED");
        assertThat(data.status(tomorrow)).isEqualTo("PROPOSED");
        assertThat(data.status(rejected)).isEqualTo("REJECTED");
        assertThatThrownBy(() -> expiryService.expireForNightAudit(LocalDate.parse("2026-12-04")))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    private long reservation(int version) {
        long id = data.reservation(guestId, STD, "2026-12-04", "2026-12-06");
        views.put(id, ProposalTestData.view(id, guestId, STD, "2026-12-04", "2026-12-06", version));
        return id;
    }
}
