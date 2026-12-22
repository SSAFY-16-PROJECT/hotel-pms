package com.ssafy.hotelpms.operations.nightaudit;

import static com.ssafy.hotelpms.operations.nightaudit.NightAuditTestData.TODAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult.Failure;
import com.ssafy.hotelpms.operations.nightaudit.domain.NightAuditTrigger;
import com.ssafy.hotelpms.operations.nightaudit.service.NightAuditGuard;
import com.ssafy.hotelpms.operations.nightaudit.service.NightAuditRunRecorder;
import com.ssafy.hotelpms.operations.nightaudit.service.NightAuditRunRecorder.Attempt;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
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
class NightAuditRunRecorderTest {

    @Autowired
    NightAuditRunRecorder recorder;

    @Autowired
    NightAuditGuard guard;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    TransactionTemplate transactionTemplate;

    long actorId;

    @BeforeEach
    void setUp() {
        NightAuditTestData data = new NightAuditTestData(jdbcTemplate);
        data.reset();
        actorId = data.user("na-admin", Role.ADMIN);
    }

    @Test
    @DisplayName("시작: RUNNING을 먼저 커밋하고, 실패한 날은 같은 행에서 시도 횟수만 늘어남")
    void start_reusesRow() {
        Attempt first = start();
        assertThat(run()).containsEntry("status", "RUNNING").containsEntry("attempt_count", 1);
        recorder.fail(first, new Failure("객실료 요금 없음", 188L, "R-188"));
        assertThat(run()).containsEntry("status", "FAILED").containsEntry("last_error", "객실료 요금 없음");
        assertThat(jdbcTemplate.queryForObject("SELECT result #>> '{failure,reservationNo}' FROM night_audit_run",
                String.class)).isEqualTo("R-188");

        Attempt second = start();
        complete(second);

        assertThat(second.runId()).isEqualTo(first.runId());
        assertThat(run()).containsEntry("status", "DONE").containsEntry("attempt_count", 2)
                .containsEntry("last_error", "객실료 요금 없음");
        assertRejected(this::start, OperationsErrorCode.NA_ALREADY_DONE);
    }

    @Test
    @DisplayName("시작: 서버가 멈춰 남은 RUNNING은 다시 시작할 수 있음")
    void start_abandonedRun() {
        start();

        assertThat(guard.isRunning()).isFalse();
        start();
        assertThat(run()).containsEntry("status", "RUNNING").containsEntry("attempt_count", 2);
    }

    @Test
    @DisplayName("잠금: 마감 중에는 실행 중으로 보이고, 겹친 시작은 끝날 때까지 기다린 뒤 O064")
    void lock_secondStartWaits() {
        Attempt attempt = start();

        CompletableFuture<Attempt> second = transactionTemplate.execute(status -> {
            recorder.lock(attempt);
            assertThat(guard.isRunning()).isTrue();
            CompletableFuture<Attempt> waiting = CompletableFuture.supplyAsync(this::start);
            assertThatThrownBy(() -> waiting.get(300, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            recorder.complete(attempt, emptyResult());
            return waiting;
        });

        assertThatThrownBy(second::join).cause().isInstanceOfSatisfying(CustomException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(OperationsErrorCode.NA_ALREADY_DONE));
        assertThat(guard.isRunning()).isFalse();
        assertThat(run()).containsEntry("status", "DONE").containsEntry("attempt_count", 1);
    }

    @Test
    @DisplayName("잠금: 두 실행이 함께 시작했으면 하나만 마감하고 나머지는 O065, 완료 기록을 실패로 덮지 않음")
    void lock_onlyOneCompletes() {
        Attempt first = start();
        Attempt second = start();
        complete(first);

        assertRejected(() -> complete(second), OperationsErrorCode.NA_RUNNING);
        recorder.fail(second, new Failure("늦은 실패", null, null));

        assertThat(run()).containsEntry("status", "DONE").containsEntry("last_error", null);
    }

    private Attempt start() {
        return recorder.start(TODAY, NightAuditTrigger.MANUAL, actorId);
    }

    private void complete(Attempt attempt) {
        transactionTemplate.executeWithoutResult(status -> {
            recorder.lock(attempt);
            recorder.complete(attempt, emptyResult());
        });
    }

    private static ClosingResult emptyResult() {
        return new ClosingResult(List.of(), List.of(), List.of(), List.of(), null);
    }

    private Map<String, Object> run() {
        return jdbcTemplate.queryForMap("SELECT status, attempt_count, last_error FROM night_audit_run");
    }

    private static void assertRejected(ThrowingCallable call, OperationsErrorCode errorCode) {
        assertThatThrownBy(call).isInstanceOfSatisfying(CustomException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(errorCode));
    }
}
