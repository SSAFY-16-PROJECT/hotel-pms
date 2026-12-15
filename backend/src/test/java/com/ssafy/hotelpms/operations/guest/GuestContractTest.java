package com.ssafy.hotelpms.operations.guest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.contract.guest.GuestContract;
import com.ssafy.hotelpms.contract.guest.GuestContract.GuestBrief;
import com.ssafy.hotelpms.contract.guest.GuestContract.GuestInput;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// 테스트 데이터 구분: 게스트 번호 +8210270…
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class GuestContractTest {

    @Autowired
    GuestContract guestContract;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM guest WHERE phone LIKE '+8210270%'");
    }

    @Test
    @DisplayName("새 번호: 정규화한 번호와 대문자 영문 이름으로 만든다")
    void findOrCreate_newPhone_createsGuest() {
        long id = guestContract.findOrCreate(
                new GuestInput(" 김계약 ", "kim   gyeyak", "010-2700-0001", "kr", " kim@mail.example "));

        Map<String, Object> row = row(id);
        assertThat(row.get("phone")).isEqualTo("+821027000001");
        assertThat(row.get("name_ko")).isEqualTo("김계약");
        assertThat(row.get("name_en")).isEqualTo("KIM GYEYAK");
        assertThat(row.get("nationality")).isEqualTo("KR");
        assertThat(row.get("email")).isEqualTo("kim@mail.example");
        assertThat(row.get("version")).isEqualTo(0);
    }

    @Test
    @DisplayName("같은 번호: 기존 id를 돌려주고 빈 칸만 채운다")
    void findOrCreate_samePhone_fillsBlanksOnly() {
        long id = guestContract.findOrCreate(
                new GuestInput("김계약", null, "01027000002", null, "real@mail.example"));

        long again = guestContract.findOrCreate(new GuestInput(
                "다른이름", "Other Name", "+82 10-2700-0002", "JP", "temp@guest.staylink.test"));

        assertThat(again).isEqualTo(id);
        Map<String, Object> row = row(id);
        assertThat(row.get("name_ko")).isEqualTo("김계약");
        assertThat(row.get("name_en")).isEqualTo("OTHER NAME");
        assertThat(row.get("nationality")).isEqualTo("JP");
        assertThat(row.get("email")).isEqualTo("real@mail.example");
        assertThat(count("+821027000002")).isEqualTo(1);
    }

    @Test
    @DisplayName("잘못된 국적은 버리고 저장한다")
    void findOrCreate_invalidNationality_savesNull() {
        long id = guestContract.findOrCreate(new GuestInput("김계약", null, "010-2700-0003", "KOR", null));

        assertThat(row(id).get("nationality")).isNull();
    }

    @Test
    @DisplayName("전화번호에 숫자가 없으면 phone 필드 오류")
    void findOrCreate_noPhoneDigits_rejects() {
        assertThatThrownBy(() -> guestContract.findOrCreate(new GuestInput("김계약", null, "없음", null, null)))
                .isInstanceOfSatisfying(CustomException.class, e -> assertThat(field(e)).isEqualTo("phone"));
    }

    @Test
    @DisplayName("이름이 둘 다 비면 name 필드 오류")
    void findOrCreate_noName_rejects() {
        assertThatThrownBy(() -> guestContract.findOrCreate(new GuestInput(" ", null, "010-2700-0004", null, null)))
                .isInstanceOfSatisfying(CustomException.class, e -> assertThat(field(e)).isEqualTo("name"));
    }

    @Test
    @DisplayName("같은 새 번호가 동시에 와도 한 행만 생긴다")
    void findOrCreate_concurrentSamePhone_createsOneRow() throws Exception {
        int threads = 4;
        CountDownLatch start = new CountDownLatch(1);
        Callable<Long> call = () -> {
            start.await();
            return guestContract.findOrCreate(new GuestInput("김동시", null, "010-2700-0005", null, null));
        };
        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            List<Future<Long>> futures = IntStream.range(0, threads)
                    .mapToObj(i -> executor.submit(call)).toList();
            start.countDown();
            List<Long> ids = futures.stream().map(future -> {
                try {
                    return future.get();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).distinct().toList();
            assertThat(ids).hasSize(1);
        }
        assertThat(count("+821027000005")).isEqualTo(1);
    }

    @Test
    @DisplayName("검색: 이름·이메일·번호 일부로 찾고 최근 것부터")
    void searchGuestIds_matchesNameEmailPhone() {
        long first = guestContract.findOrCreate(
                new GuestInput("박검색", null, "010-2700-0006", null, "find.me@mail.example"));
        long second = guestContract.findOrCreate(new GuestInput(null, "Lee Search", "010-2700-0007", null, null));

        assertThat(guestContract.searchGuestIds("박검색")).containsExactly(first);
        assertThat(guestContract.searchGuestIds("lee sea")).containsExactly(second);
        assertThat(guestContract.searchGuestIds("FIND.ME")).containsExactly(first);
        assertThat(guestContract.searchGuestIds("010-2700-000")).containsSubsequence(second, first);
        assertThat(guestContract.searchGuestIds("  ")).isEmpty();
        assertThat(guestContract.searchGuestIds("%")).doesNotContain(first, second);
    }

    @Test
    @DisplayName("요약: 연락처·이메일은 가린 값")
    void findGuestBriefs_masksContact() {
        long id = guestContract.findOrCreate(
                new GuestInput("최요약", null, "010-2700-0008", "KR", "brief@mail.example"));

        GuestBrief brief = guestContract.findGuestBriefs(List.of(id)).get(id);

        assertThat(brief.maskedPhone()).isEqualTo("010-****-0008");
        assertThat(brief.maskedEmail()).isEqualTo("br***@mail.example");
        assertThat(brief.nameKo()).isEqualTo("최요약");
    }

    private Map<String, Object> row(long id) {
        return jdbcTemplate.queryForMap("SELECT * FROM guest WHERE id = ?", id);
    }

    private int count(String phone) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM guest WHERE phone = ?", Integer.class, phone);
    }

    @SuppressWarnings("unchecked")
    private static String field(CustomException e) {
        return ((List<FieldErrorResponse>) e.getDetail()).getFirst().field();
    }
}
