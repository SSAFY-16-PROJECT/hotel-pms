package com.ssafy.mockota.ari;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.mockota.TestcontainersConfiguration;
import com.ssafy.mockota.notif.PmsNotifClient;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = {"ota.pms.signing-key=test-channel-secret", "ota.sender.enabled=false"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AriUpdateApiTest {

    private static final String URL = "/api/channel/ari-updates";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PmsNotifClient signer;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM ari");
        jdbc.update("DELETE FROM product");
        jdbc.update("""
                INSERT INTO product (code, name, max_occupancy, cancel_policy, free_cancel_days, active) VALUES
                ('HSD-DLX-FLEX', '디럭스 · 무료 취소', 4, 'FREE_CANCEL', 3, true),
                ('HSD-DLX-NR', '디럭스 · 환불 불가', 4, 'NON_REFUNDABLE', NULL, false),
                ('HSD-STE-NR', '스위트 · 환불 불가', 4, 'NON_REFUNDABLE', NULL, false)
                """);
    }

    @Test
    @DisplayName("받은 값을 상품과 날짜마다 저장하고, 받은 상품을 활성으로 바꾸고, 콘솔에 보여 준다")
    void storesAri() throws Exception {
        send(message("HSD", 10, item("HSD-DLX-FLEX", 3, 210000, false), item("HSD-DLX-NR", 3, 189000, true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.applied").value(2))
                .andExpect(jsonPath("$.data.ignored").value(0));

        assertThat(jdbc.queryForList("SELECT code FROM product WHERE active ORDER BY code", String.class))
                .containsExactly("HSD-DLX-FLEX", "HSD-DLX-NR");
        mockMvc.perform(get("/api/console/ari").param("stayDate", "2027-01-05"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].productCode").value("HSD-DLX-FLEX"))
                .andExpect(jsonPath("$.data[0].available").value(3))
                .andExpect(jsonPath("$.data[0].rate").value(210000))
                .andExpect(jsonPath("$.data[1].stopSell").value(true))
                .andExpect(jsonPath("$.data[2].available").isEmpty());
    }

    @Test
    @DisplayName("순번이 저장된 값보다 작거나 같으면 버린다")
    void ignoresOldSeq() throws Exception {
        send(message("HSD", 10, item("HSD-DLX-FLEX", 3, 210000, false))).andExpect(status().isOk());
        for (int seq : new int[] {9, 10}) {
            send(message("HSD", seq, item("HSD-DLX-FLEX", 9, 1000, false)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.applied").value(0))
                    .andExpect(jsonPath("$.data.ignored").value(1));
        }
        assertThat(stored()).containsEntry("available", 3).containsEntry("last_seq", 10L);

        send(message("HSD", 11, item("HSD-DLX-FLEX", 2, 220000, false)))
                .andExpect(jsonPath("$.data.applied").value(1));
        assertThat(stored()).containsEntry("available", 2).containsEntry("rate", 220000L);
    }

    @Test
    @DisplayName("서명 오류 401, 형식 오류와 다른 호텔 400, 모르는 상품 422이고 아무것도 저장하지 않는다")
    void rejectsBadMessages() throws Exception {
        String valid = message("HSD", 10, item("HSD-DLX-FLEX", 3, 210000, false));
        String now = OffsetDateTime.now().toString();
        String old = OffsetDateTime.now().minusMinutes(6).toString();
        send(valid, now, "sha256=bad").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("L013"));
        send(valid, old, sign(old, valid)).andExpect(status().isUnauthorized());
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(valid))
                .andExpect(status().isUnauthorized());

        send("{").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("L012"));
        send(message("XXX", 10, item("HSD-DLX-FLEX", 3, 210000, false))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("hotelCode"));
        send(message("HSD", 10, item("HSD-DLX-FLEX", -1, 210000, false))).andExpect(status().isBadRequest());

        send(message("HSD", 10, item("HSD-DLX-FLEX", 3, 210000, false), item("HSD-XXX-NR", 3, 210000, false)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("L014"))
                .andExpect(jsonPath("$.data.productCodes[0]").value("HSD-XXX-NR"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ari", Integer.class)).isZero();
    }

    private ResultActions send(String body) throws Exception {
        String now = OffsetDateTime.now().toString();
        return send(body, now, sign(now, body));
    }

    private ResultActions send(String body, String sentAt, String signature) throws Exception {
        return mockMvc.perform(post(URL)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Sent-At", sentAt)
                .header("X-Signature", signature)
                .content(body));
    }

    private String sign(String sentAt, String body) {
        return signer.sign(sentAt, body.getBytes(StandardCharsets.UTF_8));
    }

    private Map<String, Object> stored() {
        return jdbc.queryForMap("""
                SELECT available::int AS available, rate, last_seq FROM ari WHERE product_code = 'HSD-DLX-FLEX'
                """);
    }

    private static String message(String hotelCode, long seq, String... items) {
        return """
                {"messageId":"3e8b1d7a-0c4f-4b2a-9d6e-7f1a2b3c4d5e","messageType":"ARI_UPDATE","hotelCode":"%s",
                 "seq":%d,"items":[%s]}
                """.formatted(hotelCode, seq, String.join(",", items));
    }

    private static String item(String productCode, int available, long rate, boolean stopSell) {
        return """
                {"productCode":"%s","stayDate":"2027-01-05","available":%d,"rate":%d,"stopSell":%s,"minStay":1}
                """.formatted(productCode, available, rate, stopSell);
    }
}
