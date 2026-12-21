package com.ssafy.hotelpms.operations.guest;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.GuestStayCount;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.time.LocalDate;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class GuestQueryApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    SalesContractService salesContract;

    GuestTestData data;
    MockHttpSession admin;

    @BeforeEach
    void setUp() {
        data = new GuestTestData(jdbcTemplate);
        data.reset();
        admin = data.login("guest-query-admin", Role.ADMIN);
    }

    @Test
    @DisplayName("목록: 가린 연락처, 임시 이메일 표시, 방문 수, 최근 것부터")
    void findGuests_masksAndCountsStays() throws Exception {
        long kim = data.insertGuest("김조회", "KIM JOHOE", "KR", "minji@mail.example", "+821027100001", null);
        long maria = data.insertGuest(null, "MARIA JOHOE", "PH", "maria@guest.staylink.test", "+821027100002", null);
        doReturn(List.of(new GuestStayCount(kim, 2, LocalDate.parse("2026-09-11"))))
                .when(salesContract).countStays(any());

        mockMvc.perform(get("/api/guests").param("q", "johoe").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].guestId").value(maria))
                .andExpect(jsonPath("$.data.content[0].guestName").value("MARIA JOHOE"))
                .andExpect(jsonPath("$.data.content[0].otaTempEmail").value(true))
                .andExpect(jsonPath("$.data.content[0].visitCount").value(0))
                .andExpect(jsonPath("$.data.content[0].lastStayDate").value(nullValue()))
                .andExpect(jsonPath("$.data.content[1].guestName").value("김조회"))
                .andExpect(jsonPath("$.data.content[1].phone").value("010-****-0001"))
                .andExpect(jsonPath("$.data.content[1].email").value("mi***@mail.example"))
                .andExpect(jsonPath("$.data.content[1].otaTempEmail").value(false))
                .andExpect(jsonPath("$.data.content[1].visitCount").value(2))
                .andExpect(jsonPath("$.data.content[1].lastStayDate").value("2026-09-11"));
    }

    @Test
    @DisplayName("목록: 하이픈 섞인 번호 일부로 찾고 페이지를 나눈다")
    void findGuests_phoneSearchAndPaging() throws Exception {
        data.insertGuest("박번호", null, null, null, "+821027100003", null);
        long last = data.insertGuest("최번호", null, null, null, "+821027100004", null);

        mockMvc.perform(get("/api/guests").param("q", "010-2710-000").param("size", "1").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].guestId").value(last))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(1))
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.totalPages").value(2));
    }

    @Test
    @DisplayName("목록: 결과가 없으면 빈 content")
    void findGuests_noMatch_returnsEmpty() throws Exception {
        mockMvc.perform(get("/api/guests").param("q", "없는게스트이름").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(0))
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    @DisplayName("목록: size 200 초과, page 음수는 400")
    void findGuests_invalidPaging_returns400() throws Exception {
        mockMvc.perform(get("/api/guests").param("size", "201").session(admin))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data[0].field").value("size"));
        mockMvc.perform(get("/api/guests").param("page", "-1").session(admin))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("page"));
    }

    @Test
    @DisplayName("상세: 예약 이력은 체크인일 최신순, 타입 코드와 마지막 유효 배정 호실")
    void findGuest_returnsReservationsWithRoom() throws Exception {
        long guestId = data.insertGuest(
                "김상세", "KIM SANGSE", "KR", "kim@mail.example", "+821027100005", "고층 선호");
        long old = data.insertReservation(guestId, "2026-09-11", "2026-09-13");
        long recent = data.insertReservation(guestId, "2026-12-04", "2026-12-06");
        long room1 = data.insertRoom("8801");
        long room2 = data.insertRoom("8802");
        data.insertAssignment(recent, room1, "2026-12-04", "2026-12-05", false);
        data.insertAssignment(recent, room2, "2026-12-05", "2026-12-06", false);
        data.insertAssignment(old, room1, "2026-09-11", "2026-09-13", true);
        doReturn(List.of(
                GuestTestData.view(old, "R260911-0021", guestId, 1,
                        "2026-09-11", "2026-09-13", "CHECKED_OUT", 238000),
                GuestTestData.view(recent, "R261130-0012", guestId, 3,
                        "2026-12-04", "2026-12-06", "CONFIRMED", 129000)))
                .when(salesContract).findByGuest(anyLong());
        doReturn(List.of(new GuestStayCount(guestId, 1, LocalDate.parse("2026-09-11"))))
                .when(salesContract).countStays(any());

        mockMvc.perform(get("/api/guests/{id}", guestId).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.guestId").value(guestId))
                .andExpect(jsonPath("$.data.phone").value("010-****-0005"))
                .andExpect(jsonPath("$.data.email").value("ki***@mail.example"))
                .andExpect(jsonPath("$.data.preferenceMemo").value("고층 선호"))
                .andExpect(jsonPath("$.data.visitCount").value(1))
                .andExpect(jsonPath("$.data.version").value(0))
                .andExpect(jsonPath("$.data.createdAt").exists())
                .andExpect(jsonPath("$.data.reservations.length()").value(2))
                .andExpect(jsonPath("$.data.reservations[0].reservationId").value(recent))
                .andExpect(jsonPath("$.data.reservations[0].roomTypeCode").value("DLX"))
                .andExpect(jsonPath("$.data.reservations[0].roomNo").value("8802"))
                .andExpect(jsonPath("$.data.reservations[0].totalAmount").value(129000))
                .andExpect(jsonPath("$.data.reservations[1].reservationId").value(old))
                .andExpect(jsonPath("$.data.reservations[1].roomNo").value(nullValue()))
                .andExpect(jsonPath("$.data.reservations[1].status").value("CHECKED_OUT"));
    }

    @Test
    @DisplayName("상세: 없는 게스트는 404")
    void findGuest_missing_returns404() throws Exception {
        mockMvc.perform(get("/api/guests/{id}", 99_999_999L).session(admin))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
    }

    @Test
    @DisplayName("하우스키핑 계정 403")
    void housekeeping_forbidden() throws Exception {
        MockHttpSession housekeeper = data.login("guest-query-hk", Role.HOUSEKEEPING);

        mockMvc.perform(get("/api/guests").session(housekeeper))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
        mockMvc.perform(get("/api/guests/{id}", 1L).session(housekeeper))
                .andExpect(status().isForbidden());
    }
}
