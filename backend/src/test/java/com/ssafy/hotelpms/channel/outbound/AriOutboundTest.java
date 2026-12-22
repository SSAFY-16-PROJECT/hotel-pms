package com.ssafy.hotelpms.channel.outbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.channel.inbound.service.OtaSignatureVerifier;
import com.ssafy.hotelpms.channel.outbound.service.AriSendService;
import com.ssafy.hotelpms.channel.outbound.service.AriSendService.Result;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.OutOfOrderCommand;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCountCommand;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository;
import com.ssafy.hotelpms.sales.roomtype.RoomTypeTestData;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AriOutboundTest {

    private static final FakeOta OTA = new FakeOta();
    private static final LocalDate D4 = LocalDate.parse("2026-12-04");
    private static final LocalDate D5 = LocalDate.parse("2026-12-05");
    private static final LocalDate D6 = LocalDate.parse("2026-12-06");
    private static final String ALL_DAYS = "[\"MON\",\"TUE\",\"WED\",\"THU\",\"FRI\",\"SAT\",\"SUN\"]";

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("pms.channel.ota-base-url", OTA::baseUrl);
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    JsonMapper jsonMapper;

    @Autowired
    InventoryJdbcRepository inventoryRepository;

    @Autowired
    RoomCountContract roomCountContract;

    @Autowired
    AriSendService ariSendService;

    @Autowired
    OtaSignatureVerifier signatureVerifier;

    RoomTypeTestData data;
    MockHttpSession admin;
    long adminId;
    long typeId;
    long flexId;
    long nrId;

    @BeforeEach
    void setUp() {
        OTA.reset();
        data = new RoomTypeTestData(jdbcTemplate);
        admin = data.login("ari-admin", Role.ADMIN);
        adminId = data.userId("ari-admin");
        clean();
        data.resetBase();
        data.ensureRatePlans();
        flexId = data.ratePlanId("RT_FLEX");
        nrId = data.ratePlanId("RT_NR");
        jdbcTemplate.update("UPDATE rate_plan SET on_sale = true WHERE id IN (?, ?)", flexId, nrId);
        typeId = data.insertRoomType("T94", 94, "0.050", true);
        for (LocalDate date : List.of(D4, D5, D6)) {
            data.setRoomCount(typeId, date.toString(), 40);
            jdbcTemplate.update("""
                    INSERT INTO daily_rate (room_type_id, rate_plan_id, stay_date, amount)
                    VALUES (?, ?, ?, 200000), (?, ?, ?, 180000)
                    """, typeId, flexId, date, typeId, nrId, date);
        }
        map("HSD-T94-FLEX", flexId, "ACTIVE");
        map("HSD-T94-NR", nrId, "ACTIVE");
    }

    @AfterEach
    void clean() {
        jdbcTemplate.update("DELETE FROM outbox_message");
        jdbcTemplate.update("DELETE FROM channel_mapping WHERE room_type_id IN " + RoomTypeTestData.TEST_TYPES);
        data.deleteTestTypes();
    }

    @Test
    @DisplayName("판매 수, 고장, 호실 수가 바뀐 날짜만 적고, 대기 중인 날짜는 다시 적지 않는다")
    void inventoryChangesAreQueued() {
        inventoryRepository.addSold(typeId, List.of(D4), 1);
        assertThat(pendingKeys()).containsExactly(key(D4));

        roomCountContract.reduceForOutOfOrder(new OutOfOrderCommand(typeId, D4, D5, adminId));
        assertThat(pendingKeys()).containsExactly(key(D4), key(D5));

        roomCountContract.changeRoomCount(new RoomCountCommand(typeId, 1, D5, adminId));
        assertThat(pendingKeys()).containsExactly(key(D4), key(D5), key(D6));
    }

    @Test
    @DisplayName("판매 중지, 요금, 타입과 요금제 판매 여부를 바꾸면 해당 날짜를 적는다")
    void salesChangesAreQueued() throws Exception {
        mockMvc.perform(put("/api/inventory/stop-sell").session(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"roomTypeId":%d,"from":"2026-12-05","to":"2026-12-05","weekdays":%s,"stopSell":true}
                                """.formatted(typeId, ALL_DAYS)))
                .andExpect(status().isOk());
        assertThat(pendingKeys()).containsExactly(key(D5));

        jdbcTemplate.update("DELETE FROM outbox_message");
        mockMvc.perform(post("/api/rates/bulk").session(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"roomTypeId":%d,"from":"2026-12-04","to":"2026-12-06","weekdays":%s,
                                 "ratePlanIds":[%d],"method":"SET","amount":210000}
                                """.formatted(typeId, ALL_DAYS, flexId)))
                .andExpect(status().isOk());
        assertThat(pendingKeys()).containsExactly(key(D4), key(D5), key(D6));

        jdbcTemplate.update("DELETE FROM outbox_message");
        updateType("0.050", true, 0);
        assertThat(pendingKeys()).isEmpty();
        updateType("0.050", false, 1);
        assertThat(pendingKeys()).containsExactly(key(D4), key(D5), key(D6));
    }

    @Test
    @DisplayName("이미 마감한 날짜는 판매 중지로 보낸다")
    void closedBusinessDateIsSentAsStopSell() {
        jdbcTemplate.update("UPDATE hotel_setting SET current_business_date = ?", D5);
        inventoryRepository.addSold(typeId, List.of(D4, D5), 1);

        ariSendService.sendDue();

        assertThat(OTA.received()).extracting(received -> {
            JsonNode item = jsonMapper.readTree(received.body()).path("items").get(0);
            return item.path("stayDate").asString() + " " + item.path("stopSell").asBoolean();
        }).containsExactlyInAnyOrder("2026-12-04 true", "2026-12-05 false");
    }

    @Test
    @DisplayName("연결된 상품을 한 메시지에 담아 서명해서 보낸다. 남은 수는 허용치를 더한 값이다")
    void sendsCurrentValues() {
        jdbcTemplate.update("UPDATE channel_mapping SET status = 'CLOSED' WHERE ota_product_code = 'HSD-T94-NR'");
        inventoryRepository.addSold(typeId, List.of(D4), 5);
        inventoryRepository.addSold(typeId, List.of(D4), 2);

        assertThat(ariSendService.sendDue()).isEqualTo(new Result(1, true));

        FakeOta.Received received = OTA.received().getFirst();
        assertThat(received.signature()).isEqualTo(
                signatureVerifier.sign(received.sentAt(), received.body().getBytes(StandardCharsets.UTF_8)));
        JsonNode body = jsonMapper.readTree(received.body());
        assertThat(body.path("messageType").asString()).isEqualTo("ARI_UPDATE");
        assertThat(body.path("hotelCode").asString()).isEqualTo("HSD");
        assertThat(body.path("seq").asLong()).isPositive();
        assertThat(body.path("items")).hasSize(2);
        JsonNode flex = body.path("items").get(0);
        assertThat(flex.path("productCode").asString()).isEqualTo("HSD-T94-FLEX");
        assertThat(flex.path("stayDate").asString()).isEqualTo("2026-12-04");
        assertThat(flex.path("available").asInt()).isEqualTo(35);
        assertThat(flex.path("rate").asLong()).isEqualTo(200_000);
        assertThat(flex.path("stopSell").asBoolean()).isFalse();
        assertThat(flex.path("minStay").asInt()).isEqualTo(1);
        assertThat(body.path("items").get(1).path("stopSell").asBoolean()).isTrue();

        assertThat(row()).containsEntry("status", "SENT").containsEntry("attempts", 1);
        assertThat(ariSendService.sendDue()).isEqualTo(new Result(0, true));
    }

    @Test
    @DisplayName("요금이 없거나 타입 판매가 꺼져 있으면 판매 중지로 보내고, 넘게 팔린 날은 0으로 보낸다")
    void sendsClosedValues() {
        jdbcTemplate.update("DELETE FROM daily_rate WHERE room_type_id = ? AND rate_plan_id = ?", typeId, nrId);
        inventoryRepository.addSold(typeId, List.of(D4), 50);
        ariSendService.sendDue();
        JsonNode items = items(0);
        assertThat(items.get(0).path("available").asInt()).isZero();
        assertThat(items.get(0).path("stopSell").asBoolean()).isFalse();
        assertThat(items.get(1).path("rate").asLong()).isZero();
        assertThat(items.get(1).path("stopSell").asBoolean()).isTrue();

        jdbcTemplate.update("UPDATE room_type SET on_sale = false WHERE id = ?", typeId);
        inventoryRepository.addSold(typeId, List.of(D5), 1);
        ariSendService.sendDue();
        assertThat(items(1).get(0).path("stopSell").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("연결된 상품이 없으면 보내지 않고 건너뜀으로 끝낸다")
    void skipsUnmappedType() {
        jdbcTemplate.update("DELETE FROM channel_mapping WHERE room_type_id = ?", typeId);
        inventoryRepository.addSold(typeId, List.of(D4), 1);
        assertThat(ariSendService.sendDue()).isEqualTo(new Result(0, true));
        assertThat(OTA.received()).isEmpty();
        assertThat(row()).containsEntry("status", "SKIPPED").containsEntry("last_error", "판매 중·판매 중지 상품 없음");
    }

    @Test
    @DisplayName("오류 응답이면 간격을 늘려 다시 보내고 5번째에 실패로 끝낸다. 메시지 ID는 같고 순번은 커진다")
    void retriesThenFails() {
        OTA.reply(500);
        inventoryRepository.addSold(typeId, List.of(D4), 1);
        for (int attempt = 1; attempt <= 4; attempt++) {
            ariSendService.sendDue();
            assertThat(row()).containsEntry("status", "RETRY_WAIT").containsEntry("attempts", attempt)
                    .containsEntry("last_error", "HTTP 500");
            assertThat((int) row().get("wait")).isBetween((10 << (attempt - 1)) - 3, 10 << (attempt - 1));
            jdbcTemplate.update("UPDATE outbox_message SET next_attempt_at = now()");
        }
        ariSendService.sendDue();
        assertThat(row()).containsEntry("status", "FAILED").containsEntry("attempts", 5);
        ariSendService.sendDue();

        List<JsonNode> bodies = OTA.received().stream().map(r -> jsonMapper.readTree(r.body())).toList();
        assertThat(bodies).hasSize(5);
        assertThat(bodies.stream().map(b -> b.path("messageId").asString()).distinct()).hasSize(1);
        assertThat(bodies.stream().map(b -> b.path("seq").asLong()).toList()).isSorted().doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("OTA가 꺼져 있으면 시도 횟수를 쓰지 않고 미뤘다가, 켜지면 지금 값을 보낸다")
    void waitsWhileOtaIsDown() {
        OTA.goDown();
        inventoryRepository.addSold(typeId, List.of(D4, D5), 1);
        assertThat(ariSendService.sendDue()).isEqualTo(new Result(0, false));
        assertThat(jdbcTemplate.queryForList("SELECT status || attempts FROM outbox_message", String.class))
                .containsExactly("RETRY_WAIT0", "RETRY_WAIT0");

        jdbcTemplate.update("UPDATE inventory SET sold_count = 10 WHERE room_type_id = ?", typeId);
        jdbcTemplate.update("UPDATE outbox_message SET next_attempt_at = now()");
        OTA.reset();
        assertThat(ariSendService.sendDue()).isEqualTo(new Result(2, true));
        assertThat(items(0).get(0).path("available").asInt()).isEqualTo(32);
    }

    @Test
    @DisplayName("5초 넘게 응답이 없으면 그 건만 한 번 시도한 것으로 세고 나머지는 미룬다")
    void countsTimeoutOnce() {
        OTA.goSilent();
        inventoryRepository.addSold(typeId, List.of(D4, D5), 1);
        assertThat(ariSendService.sendDue()).isEqualTo(new Result(0, false));
        assertThat(OTA.received()).hasSize(1);
        assertThat(jdbcTemplate.queryForList(
                "SELECT status || attempts || last_error FROM outbox_message ORDER BY id", String.class))
                .containsExactly("RETRY_WAIT1타임아웃", "RETRY_WAIT0타임아웃");
    }

    private void updateType(String overbookRate, boolean onSale, int version) throws Exception {
        mockMvc.perform(put("/api/room-types/{id}", typeId).session(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nameKo":"새 이름","nameEn":"New","rank":94,"baseOccupancy":2,"maxOccupancy":3,
                                 "overbookRate":%s,"onSale":%s,"version":%d}
                                """.formatted(overbookRate, onSale, version)))
                .andExpect(status().isOk());
    }

    private void map(String productCode, long ratePlanId, String status) {
        jdbcTemplate.update("""
                INSERT INTO channel_mapping (ota_product_code, room_type_id, rate_plan_id, status, activated_at)
                VALUES (?, ?, ?, ?, now())
                """, productCode, typeId, ratePlanId, status);
    }

    private JsonNode items(int index) {
        return jsonMapper.readTree(OTA.received().get(index).body()).path("items");
    }

    private Map<String, Object> row() {
        return jdbcTemplate.queryForMap("""
                SELECT status, attempts::int AS attempts, last_error,
                       extract(epoch FROM next_attempt_at - now())::int AS wait
                FROM outbox_message
                """);
    }

    private List<String> pendingKeys() {
        return jdbcTemplate.queryForList(
                "SELECT merge_key FROM outbox_message WHERE status = 'PENDING' ORDER BY merge_key", String.class);
    }

    private String key(LocalDate date) {
        return "ARI:" + typeId + ":" + date;
    }
}
