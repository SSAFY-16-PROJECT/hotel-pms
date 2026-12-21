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
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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
        assertThat(start().attemptCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("잠금: 마감 중에는 실행 중으로 보이고 두 번째 시작은 O065")
    void lock_blocksSecondRun() {
        Attempt attempt = start();

        whileLocked(attempt, () -> {
            assertThat(guard.isRunning()).isTrue();
            assertRejected(this::start, OperationsErrorCode.NA_RUNNING);
        });
        assertThat(guard.isRunning()).isFalse();
        assertThat(run()).containsEntry("attempt_count", 1);
    }

    @Test
    @DisplayName("잠금: 다른 실행이 뒤에 시작했으면 먼저 시작한 쪽은 O065, 실패 기록도 남기지 않음")
    void lock_overtaken() {
        Attempt overtaken = start();
        Attempt current = start();

        assertRejected(() -> complete(overtaken), OperationsErrorCode.NA_RUNNING);
        recorder.fail(overtaken, new Failure("늦은 실패", null, null));

        assertThat(run()).containsEntry("status", "RUNNING").containsEntry("last_error", null);
        complete(current);
        assertThat(run()).containsEntry("status", "DONE");
    }

    @Test
    @DisplayName("잠금: 실행 중 확인이 잠깐 잡은 잠금은 기다렸다가 진행")
    void lock_waitsForGuard() throws Exception {
        Attempt attempt = start();
        CountDownLatch shared = new CountDownLatch(1);
        CompletableFuture<Void> guardLike = CompletableFuture.runAsync(() ->
                transactionTemplate.executeWithoutResult(status -> {
                    jdbcTemplate.queryForList("SELECT 1 FROM night_audit_run FOR KEY SHARE");
                    shared.countDown();
                    jdbcTemplate.queryForList("SELECT pg_sleep(0.3)");
                }));
        assertThat(shared.await(5, TimeUnit.SECONDS)).isTrue();

        complete(attempt);

        guardLike.join();
        assertThat(run()).containsEntry("status", "DONE");
    }

    @Test
    @DisplayName("잠금: 짧은 대기 시간은 실행 기록에만 쓰고 뒤 잠금에는 남기지 않음")
    void lock_resetsTimeout() {
        Attempt attempt = start();

        String timeout = transactionTemplate.execute(status -> {
            recorder.lock(attempt);
            return jdbcTemplate.queryForObject("SHOW lock_timeout", String.class);
        });

        assertThat(timeout).isEqualTo("0");
    }

    private Attempt start() {
        return recorder.start(TODAY, NightAuditTrigger.MANUAL, actorId);
    }

    private void complete(Attempt attempt) {
        transactionTemplate.executeWithoutResult(status -> {
            recorder.lock(attempt);
            recorder.complete(attempt, new ClosingResult(List.of(), List.of(), List.of(), List.of(), null));
        });
    }

    private void whileLocked(Attempt attempt, Runnable check) {
        transactionTemplate.executeWithoutResult(status -> {
            recorder.lock(attempt);
            try {
                CompletableFuture.runAsync(check).join();
            } catch (CompletionException e) {
                throw e.getCause() instanceof AssertionError error ? error : new AssertionError(e);
            }
        });
    }

    private Map<String, Object> run() {
        return jdbcTemplate.queryForMap("SELECT status, attempt_count, last_error FROM night_audit_run");
    }

    private static void assertRejected(ThrowingCallable call, OperationsErrorCode errorCode) {
        assertThatThrownBy(call).isInstanceOfSatisfying(CustomException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(errorCode));
    }
}
