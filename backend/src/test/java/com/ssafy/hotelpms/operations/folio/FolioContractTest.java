package com.ssafy.hotelpms.operations.folio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.folio.FolioContract;
import com.ssafy.hotelpms.contract.folio.FolioContract.OpenFolioCommand;
import com.ssafy.hotelpms.contract.folio.FolioContract.PaymentCommand;
import com.ssafy.hotelpms.contract.folio.FolioContract.SettleCommand;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class FolioContractTest {

    private static final LocalDate NOV_20 = LocalDate.parse("2026-11-20");
    private static final LocalDate DEC_01 = LocalDate.parse("2026-12-01");

    @Autowired
    FolioContract folioContract;

    @Autowired
    JdbcTemplate jdbcTemplate;

    FolioTestData data;
    long actorId;
    long reservationId;

    @BeforeEach
    void setUp() {
        data = new FolioTestData(jdbcTemplate);
        data.prepareBase();
        actorId = data.user("folio-sales");
        reservationId = data.insertReservation("CONFIRMED");
    }

    @Test
    @DisplayName("폴리오 열기: OPEN으로 만들고 다시 불러도 같은 폴리오")
    void openFolio_twice_returnsSameFolio() {
        long folioId = open();

        long again = open();

        assertThat(again).isEqualTo(folioId);
        Map<String, Object> folio = jdbcTemplate.queryForMap("SELECT * FROM folio WHERE id = ?", folioId);
        assertThat(folio.get("reservation_id")).isEqualTo(reservationId);
        assertThat(folio.get("status")).isEqualTo("OPEN");
        assertThat(folio.get("opened_at")).isNotNull();
        assertThat(count("SELECT count(*) FROM folio WHERE reservation_id = ?", reservationId)).isEqualTo(1);
    }

    @Test
    @DisplayName("선결제: PAYMENT·PREPAID 음수 항목, 영업일·수단·작성자 저장")
    void recordPrepaid_savesNegativePrepaid() {
        long folioId = open();

        prepaid(420000, "CARD");

        Map<String, Object> item = items(folioId).getFirst();
        assertThat(item.get("item_type")).isEqualTo("PAYMENT");
        assertThat(item.get("code")).isEqualTo("PREPAID");
        assertThat(item.get("amount")).isEqualTo(-420000L);
        assertThat(item.get("method")).isEqualTo("CARD");
        assertThat(item.get("business_date").toString()).isEqualTo("2026-11-20");
        assertThat(item.get("created_by")).isEqualTo(actorId);
        assertThat(balance(folioId)).isEqualTo(-420000L);
    }

    @Test
    @DisplayName("차액 환불: 남은 금액이 충분한 가장 이른 결제에 연결한 양수 항목")
    void recordRefund_linksEarliestRefundablePayment() {
        long folioId = open();
        prepaid(100000, "CARD");
        prepaid(300000, "CASH");
        List<Map<String, Object>> payments = items(folioId);

        folioContract.recordRefund(new PaymentCommand(reservationId, 150000, "CASH", DEC_01, actorId));

        Map<String, Object> refund = items(folioId).getLast();
        assertThat(refund.get("item_type")).isEqualTo("REFUND");
        assertThat(refund.get("amount")).isEqualTo(150000L);
        assertThat(refund.get("method")).isEqualTo("CASH");
        assertThat(refund.get("ref_item_id")).isEqualTo(payments.get(1).get("id"));
        assertThat(balance(folioId)).isEqualTo(-250000L);
    }

    @Test
    @DisplayName("차액 환불: 한 결제로 다 돌려줄 수 없으면 원 결제를 비운다")
    void recordRefund_noSinglePaymentCovers_leavesRefNull() {
        long folioId = open();
        prepaid(100000, "CARD");
        prepaid(100000, "CARD");

        folioContract.recordRefund(new PaymentCommand(reservationId, 150000, "CARD", DEC_01, actorId));

        assertThat(items(folioId).getLast().get("ref_item_id")).isNull();
    }

    @Test
    @DisplayName("취소 정산: 위약금·환불을 넣고 잔액 0이면 닫는다")
    void settleAndClose_balanced_closesFolio() {
        long folioId = open();
        prepaid(420000, "CARD");

        folioContract.settleAndClose(
                new SettleCommand(reservationId, "CANCEL_FEE", 210000, 210000, "CARD", DEC_01, actorId));

        List<Map<String, Object>> items = items(folioId);
        assertThat(items).extracting(item -> item.get("code"))
                .containsExactly("PREPAID", "CANCEL_FEE", "REFUND");
        assertThat(items.get(1).get("item_type")).isEqualTo("FEE");
        assertThat(items.get(1).get("amount")).isEqualTo(210000L);
        assertThat(items.get(2).get("ref_item_id")).isEqualTo(items.getFirst().get("id"));
        assertThat(balance(folioId)).isZero();
        Map<String, Object> folio = jdbcTemplate.queryForMap("SELECT * FROM folio WHERE id = ?", folioId);
        assertThat(folio.get("status")).isEqualTo("CLOSED");
        assertThat(folio.get("closed_at")).isNotNull();
    }

    @Test
    @DisplayName("노쇼 환불 불가: 위약금만으로 잔액 0이면 환불 없이 닫는다")
    void settleAndClose_penaltyOnly_closesFolio() {
        long folioId = open();
        prepaid(420000, "CARD");

        folioContract.settleAndClose(
                new SettleCommand(reservationId, "NO_SHOW_FEE", 420000, 0, null, DEC_01, actorId));

        assertThat(items(folioId)).extracting(item -> item.get("code")).containsExactly("PREPAID", "NO_SHOW_FEE");
        assertThat(status(folioId)).isEqualTo("CLOSED");
    }

    @Test
    @DisplayName("정산 뒤 잔액이 0이 아니면 예외, 넣은 항목도 남지 않는다")
    void settleAndClose_unbalanced_rollsBack() {
        long folioId = open();
        prepaid(420000, "CARD");

        assertThatThrownBy(() -> folioContract.settleAndClose(
                new SettleCommand(reservationId, "CANCEL_FEE", 210000, 100000, "CARD", DEC_01, actorId)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(items(folioId)).hasSize(1);
        assertThat(status(folioId)).isEqualTo("OPEN");
    }

    @Test
    @DisplayName("닫힌 폴리오에는 기록하지 않는다(O010)")
    void recordPrepaid_closedFolio_rejects() {
        open();
        prepaid(420000, "CARD");
        folioContract.settleAndClose(
                new SettleCommand(reservationId, "CANCEL_FEE", 210000, 210000, "CARD", DEC_01, actorId));

        assertThatThrownBy(() -> prepaid(10000, "CARD"))
                .isInstanceOfSatisfying(CustomException.class,
                        e -> assertThat(e.getErrorCode().getCode()).isEqualTo("O010"));
    }

    @Test
    @DisplayName("위약금 코드가 아니면 거부")
    void settleAndClose_nonPenaltyCode_rejects() {
        open();
        prepaid(420000, "CARD");

        assertThatThrownBy(() -> folioContract.settleAndClose(
                new SettleCommand(reservationId, "MINIBAR", 210000, 210000, "CARD", DEC_01, actorId)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("원장 항목은 DB에서도 고치거나 지울 수 없다")
    void folioItem_updateOrDelete_rejectedByTrigger() {
        long folioId = open();
        prepaid(420000, "CARD");
        long itemId = (long) items(folioId).getFirst().get("id");

        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE folio_item SET amount = -1 WHERE id = ?", itemId))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbcTemplate.update("DELETE FROM folio_item WHERE id = ?", itemId))
                .isInstanceOf(DataAccessException.class);
    }

    private long open() {
        return folioContract.openFolio(new OpenFolioCommand(reservationId, NOV_20, actorId));
    }

    private void prepaid(long amount, String method) {
        folioContract.recordPrepaid(new PaymentCommand(reservationId, amount, method, NOV_20, actorId));
    }

    private List<Map<String, Object>> items(long folioId) {
        return jdbcTemplate.queryForList("SELECT * FROM folio_item WHERE folio_id = ? ORDER BY id", folioId);
    }

    private long balance(long folioId) {
        return jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM folio_item WHERE folio_id = ?", Long.class, folioId);
    }

    private String status(long folioId) {
        return jdbcTemplate.queryForObject("SELECT status FROM folio WHERE id = ?", String.class, folioId);
    }

    private int count(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, Integer.class, args);
    }
}
