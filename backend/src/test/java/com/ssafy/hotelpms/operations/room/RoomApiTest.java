package com.ssafy.hotelpms.operations.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import java.util.List;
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
class RoomApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    MockHttpSession admin;
    MockHttpSession housekeeper;

    @BeforeEach
    void setUp() {
        RoomTestData data = new RoomTestData(jdbcTemplate);
        admin = data.login("room-admin", Role.ADMIN);
        housekeeper = data.login("room-hk", Role.HOUSEKEEPING);
        data.resetBase();

        long room9101 = data.insertRoom("9101", 91, 1, "INSPECTED", "{HIGH_FLOOR,NEAR_ELEVATOR}", null, true);
        long room9102 = data.insertRoom("9102", 91, 2, "DIRTY", "{}", "[2026-12-02 10:15 이정은] 에어컨 소음", false);
        long room9103 = data.insertRoom("9103", 91, 1, "CLEAN", "{}", null, true);
        long room9201 = data.insertRoom("9201", 92, 3, "DIRTY", "{CORNER}", null, true);

        // 9101: 어제 끝난 고장, 12.06까지 배정
        data.insertOutOfOrder(room9101, "2026-12-01", "2026-12-03", "지난 고장", false);
        data.insertAssignment(room9101, "2026-12-04", "2026-12-06", null);
        // 9102: 오늘 퇴실 예정, 아직 투숙 중
        data.insertAssignment(room9102, "2026-12-02", "2026-12-04", "IN_HOUSE");
        // 9103: 오늘 퇴실 완료, 앞으로 고장 2건, 해제된 고장 1건
        data.insertAssignment(room9103, "2026-12-02", "2026-12-04", "CHECKED_OUT");
        data.insertOutOfOrder(room9103, "2026-12-08", "2026-12-09", "나중 고장", false);
        data.insertOutOfOrder(room9103, "2026-12-05", "2026-12-05", "먼저 고장", false);
        data.insertOutOfOrder(room9103, "2026-12-04", "2026-12-04", "해제된 고장", true);
        // 9201: 진행 중인 고장
        data.insertOutOfOrder(room9201, "2026-12-02", "2026-12-05", "에어컨 교체", false);
    }

    @Test
    @DisplayName("층 내림차순, 호실 번호 오름차순 정렬")
    void listsRoomsByFloorDescThenRoomNo() throws Exception {
        String json = mockMvc.perform(get("/api/rooms").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andReturn().getResponse().getContentAsString();

        List<String> testRoomNos = JsonPath.<List<String>>read(json, "$.data[*].roomNo").stream()
                .filter(List.of("9101", "9102", "9103", "9201")::contains)
                .toList();
        assertThat(testRoomNos).containsExactly("9201", "9101", "9102", "9103");
    }

    @Test
    @DisplayName("호실 정보와 타입 코드 반환")
    void roomFieldsComeFromRoomAndRoomTypeContract() throws Exception {
        mockMvc.perform(get("/api/rooms").session(admin))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].floor").value(91))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].roomTypeId").value(1))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].roomTypeCode").value("STD"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].features[0]").value("HIGH_FLOOR"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].features[1]").value("NEAR_ELEVATOR"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].hkStatus").value("INSPECTED"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].version").value(0))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9102')].roomTypeCode").value("SUP"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9102')].active").value(false))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9102')].memo").value("[2026-12-02 10:15 이정은] 에어컨 소음"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9201')].roomTypeCode").value("DLX"));
    }

    @Test
    @DisplayName("오늘 이후 유효한 고장 중 가장 이른 건 반환")
    void outOfOrderIsEarliestValidOneFromToday() throws Exception {
        mockMvc.perform(get("/api/rooms").session(admin))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9201')].outOfOrder.startDate").value("2026-12-02"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9201')].outOfOrder.endDate").value("2026-12-05"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9201')].outOfOrder.reason").value("에어컨 교체"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9201')].hasFutureOutOfOrder").value(true))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9103')].outOfOrder.reason").value("먼저 고장"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9103')].hasFutureOutOfOrder").value(true))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101' && @.outOfOrder == null)]").isNotEmpty())
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].hasFutureOutOfOrder").value(false));
    }

    @Test
    @DisplayName("오늘 퇴실 예정 투숙객도 앞으로 배정에 포함")
    void futureAssignmentIncludesInHouseGuestLeavingToday() throws Exception {
        mockMvc.perform(get("/api/rooms").session(admin))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].hasFutureAssignment").value(true))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9102')].hasFutureAssignment").value(true))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9103')].hasFutureAssignment").value(false))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9201')].hasFutureAssignment").value(false));
    }

    @Test
    @DisplayName("하우스키핑 계정 403")
    void housekeepingCannotListRooms() throws Exception {
        mockMvc.perform(get("/api/rooms").session(housekeeper))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
    }
}
