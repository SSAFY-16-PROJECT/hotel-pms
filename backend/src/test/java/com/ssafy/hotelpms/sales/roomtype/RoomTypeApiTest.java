package com.ssafy.hotelpms.sales.roomtype;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import java.util.List;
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

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RoomTypeApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    RoomTypeQueryContract roomTypeQueryContract;

    RoomTypeTestData data;
    MockHttpSession admin;

    @BeforeEach
    void setUp() {
        data = new RoomTypeTestData(jdbcTemplate);
        admin = data.login("room-type-admin", Role.ADMIN);
        data.resetBase();
    }

    @AfterEach
    void tearDown() {
        data.deleteTestTypes();
    }

    @Test
    @DisplayName("목록: 순위 순, 판매 중단 타입 포함, 호실 수와 허용치는 영업일 재고 행에서")
    void findRoomTypes_sortedByRankWithBusinessDateRoomCount() throws Exception {
        long closedId = data.insertRoomType("T91", 91, "0.100", false);
        long openId = data.insertRoomType("T90", 90, "0.050", true);
        data.setRoomCount(closedId, RoomTypeTestData.BUSINESS_DATE, 25);
        data.setRoomCount(openId, RoomTypeTestData.BUSINESS_DATE, 39);
        data.setRoomCount(openId, "2026-12-05", 1);

        mockMvc.perform(get("/api/room-types").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].code").value("STD"))
                .andExpect(jsonPath("$.data[3].code").value("STE"))
                .andExpect(jsonPath("$.data[4].code").value("T90"))
                .andExpect(jsonPath("$.data[4].nameEn").value("T90 English"))
                .andExpect(jsonPath("$.data[4].rank").value(90))
                .andExpect(jsonPath("$.data[4].baseOccupancy").value(2))
                .andExpect(jsonPath("$.data[4].maxOccupancy").value(3))
                .andExpect(jsonPath("$.data[4].description").doesNotExist())
                .andExpect(jsonPath("$.data[4].overbookRate").value(0.05))
                .andExpect(jsonPath("$.data[4].onSale").value(true))
                .andExpect(jsonPath("$.data[4].roomCount").value(39))
                .andExpect(jsonPath("$.data[4].overbookAllowance").value(1))
                .andExpect(jsonPath("$.data[4].version").value(0))
                .andExpect(jsonPath("$.data[5].code").value("T91"))
                .andExpect(jsonPath("$.data[5].onSale").value(false))
                .andExpect(jsonPath("$.data[5].roomCount").value(25))
                .andExpect(jsonPath("$.data[5].overbookAllowance").value(2));
    }

    @Test
    @DisplayName("목록: 재고 행이 없으면 호실 0")
    void findRoomTypes_withoutInventory_returnsZeroRoomCount() throws Exception {
        data.insertRoomType("T90", 90, "0.050", true);

        mockMvc.perform(get("/api/room-types").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[4].roomCount").value(0))
                .andExpect(jsonPath("$.data[4].overbookAllowance").value(0));
    }

    @Test
    @DisplayName("목록: 하우스키핑은 403")
    void findRoomTypes_housekeeping_forbidden() throws Exception {
        MockHttpSession housekeeper = data.login("room-type-hk", Role.HOUSEKEEPING);

        mockMvc.perform(get("/api/room-types").session(housekeeper))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
    }

    @Test
    @DisplayName("계약 ⑬: DB의 타입을 순위 순으로")
    void findRoomTypes_contract_readsDatabase() {
        long id = data.insertRoomType("T90", 90, "0.050", false);

        List<RoomTypeItem> types = roomTypeQueryContract.findRoomTypes();

        assertThat(types).extracting(RoomTypeItem::code).startsWith("STD", "SUP", "DLX", "STE");
        assertThat(types).contains(new RoomTypeItem(id, "T90", "T90 한글", 90, 3, false));
    }
}
