package com.ssafy.hotelpms.channel.overbooking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.OutOfOrderCommand;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCountCommand;
import com.ssafy.hotelpms.contract.query.SalesQueryContract;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.OverbookingCase;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository;
import com.ssafy.hotelpms.sales.roomtype.RoomTypeTestData;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OverbookingRecheckTest {

    private static final LocalDate D4 = LocalDate.parse("2026-12-04");
    private static final LocalDate D5 = LocalDate.parse("2026-12-05");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    InventoryJdbcRepository inventoryRepository;

    @Autowired
    RoomCountContract roomCountContract;

    @Autowired
    SalesQueryContract salesQueryContract;

    RoomTypeTestData data;
    MockHttpSession admin;
    long adminId;
    long typeId;

    @BeforeEach
    void setUp() {
        data = new RoomTypeTestData(jdbcTemplate);
        admin = data.login("overbooking-admin", Role.ADMIN);
        adminId = data.userId("overbooking-admin");
        clean();
        data.resetBase();
        typeId = data.insertRoomType("T95", 95, "0.050", true);
        for (LocalDate date : List.of(D4, D5)) {
            data.setRoomCount(typeId, date.toString(), 40);
        }
        jdbcTemplate.update("UPDATE inventory SET sold_count = 40 WHERE room_type_id = ?", typeId);
    }

    @AfterEach
    void clean() {
        jdbcTemplate.update("DELETE FROM outbox_message");
        data.deleteTestTypes();
    }

    @Test
    @DisplayName("실제 객실 수를 넘으면 건이 생기고, 더 넘으면 같은 건의 초과 수를 고친다")
    void overSold_opensAndUpdatesCase() {
        inventoryRepository.addSold(typeId, List.of(D4, D5), 1);
        assertThat(cases()).containsExactly("2026-12-04 1 false OPEN", "2026-12-05 1 false OPEN");
        List<Long> ids = caseIds();

        inventoryRepository.addSold(typeId, List.of(D4), 1);
        assertThat(cases()).containsExactly("2026-12-04 2 false OPEN", "2026-12-05 1 false OPEN");

        inventoryRepository.addSold(typeId, List.of(D4), 1);
        assertThat(cases()).containsExactly("2026-12-04 3 true OPEN", "2026-12-05 1 false OPEN");
        assertThat(caseIds()).isEqualTo(ids);
        assertThat(salesQueryContract.findOpenOverbookings())
                .filteredOn(overbooking -> overbooking.roomTypeCode().equals("T95"))
                .extracting(OverbookingCase::overCount).containsExactly(3, 1);
    }

    @Test
    @DisplayName("초과가 줄면 열어 두고, 사라지면 마지막 초과 수를 남기고 닫는다. 다시 넘으면 새 건을 만든다")
    void released_resolvesCase() {
        inventoryRepository.addSold(typeId, List.of(D4), 3);
        inventoryRepository.addSold(typeId, List.of(D4), -1);
        assertThat(cases()).containsExactly("2026-12-04 2 false OPEN");

        inventoryRepository.addSold(typeId, List.of(D4), -2);
        assertThat(cases()).containsExactly("2026-12-04 2 false RESOLVED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT resolved_at IS NOT NULL FROM overbooking_case WHERE room_type_id = ?", Boolean.class, typeId))
                .isTrue();

        inventoryRepository.addSold(typeId, List.of(D4), 1);
        assertThat(cases()).containsExactly("2026-12-04 2 false RESOLVED", "2026-12-04 1 false OPEN");
    }

    @Test
    @DisplayName("고장 등록으로 넘으면 건이 생기고, 고장 해제나 호실 추가로 풀리면 닫는다")
    void roomCountChanges_recheck() {
        OutOfOrderCommand outOfOrder = new OutOfOrderCommand(typeId, D4, D5, adminId);
        roomCountContract.reduceForOutOfOrder(outOfOrder);
        assertThat(cases()).containsExactly("2026-12-04 1 false OPEN", "2026-12-05 1 false OPEN");

        roomCountContract.changeRoomCount(new RoomCountCommand(typeId, 1, D5, adminId));
        assertThat(cases()).containsExactly("2026-12-04 1 false OPEN", "2026-12-05 1 false RESOLVED");

        roomCountContract.restoreForOutOfOrder(outOfOrder);
        assertThat(cases()).containsExactly("2026-12-04 1 false RESOLVED", "2026-12-05 1 false RESOLVED");
    }

    @Test
    @DisplayName("2실 넘게 초과된 날이 있어도 호실을 늘릴 수 있고, 줄이는 것은 막는다")
    void roomCountIncrease_whenOverbooked() {
        inventoryRepository.addSold(typeId, List.of(D4), 3);
        assertThat(cases()).containsExactly("2026-12-04 3 true OPEN");

        roomCountContract.changeRoomCount(new RoomCountCommand(typeId, 1, D4, adminId));
        assertThat(cases()).containsExactly("2026-12-04 2 false OPEN");

        assertThatThrownBy(() -> roomCountContract.changeRoomCount(new RoomCountCommand(typeId, -1, D4, adminId)))
                .isInstanceOf(CustomException.class)
                .hasMessage("12/4 T95가 모두 팔려 바꿀 수 없습니다");
    }

    @Test
    @DisplayName("오버부킹 허용률을 바꾸면 한도 초과 여부를 다시 계산한다")
    void overbookRateChange_rechecksLimit() throws Exception {
        inventoryRepository.addSold(typeId, List.of(D4), 2);
        assertThat(cases()).containsExactly("2026-12-04 2 false OPEN");

        mockMvc.perform(put("/api/room-types/{id}", typeId).session(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nameKo":"새 이름","nameEn":"New","rank":95,"baseOccupancy":2,"maxOccupancy":3,
                                 "overbookRate":0,"onSale":true,"version":0}
                                """))
                .andExpect(status().isOk());

        assertThat(cases()).containsExactly("2026-12-04 2 true OPEN");
    }

    @Test
    @DisplayName("동시에 10건이 넘어도 건은 하나이고 초과 수가 맞는다")
    void concurrentSales_keepOneCase() throws Exception {
        List<Callable<Void>> sales = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            sales.add(() -> {
                transactionTemplate.executeWithoutResult(status -> {
                    inventoryRepository.lockRows(typeId, List.of(D4, D5));
                    inventoryRepository.addSold(typeId, List.of(D4, D5), 1);
                });
                return null;
            });
        }
        try (ExecutorService executor = Executors.newFixedThreadPool(10)) {
            for (Future<Void> future : executor.invokeAll(sales)) {
                future.get();
            }
        }

        assertThat(cases()).containsExactly("2026-12-04 10 true OPEN", "2026-12-05 10 true OPEN");
    }

    private List<String> cases() {
        return jdbcTemplate.queryForList("""
                SELECT stay_date || ' ' || over_count || ' ' || over_limit || ' ' || status
                FROM overbooking_case WHERE room_type_id = ? ORDER BY stay_date, id
                """, String.class, typeId);
    }

    private List<Long> caseIds() {
        return jdbcTemplate.queryForList(
                "SELECT id FROM overbooking_case WHERE room_type_id = ? ORDER BY stay_date, id", Long.class, typeId);
    }
}
