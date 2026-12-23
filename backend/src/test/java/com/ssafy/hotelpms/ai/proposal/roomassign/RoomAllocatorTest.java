package com.ssafy.hotelpms.ai.proposal.roomassign;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.ArrivalRequest;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.Preference;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator.Allocation;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator.Request;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator.Result;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomOption;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomScorer;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RoomAllocatorTest {

    private static final OffsetDateTime ARRIVAL = OffsetDateTime.parse("2026-12-04T15:00:00+09:00");
    private static final long STD = 1;
    private static final long SUP = 2;
    private static final long DLX = 3;

    @DisplayName("두 예약이 같은 방을 원하면 점수 합이 큰 쪽으로 나눈다")
    @Test
    void splitsByTotalScore() {
        RoomOption high = room(901, STD, List.of("HIGH_FLOOR", "FAR_ELEVATOR"));
        RoomOption plain = room(301, STD, List.of());
        Request quiet = request(1, Preference.parsed(List.of("HIGH_FLOOR", "FAR_ELEVATOR")), List.of(high, plain));
        Request noPreference = request(2, Preference.none(), List.of(high, plain));

        Map<Long, String> rooms = roomsOf(RoomAllocator.allocate(List.of(noPreference, quiet)));

        assertThat(rooms).containsEntry(1L, "901").containsEntry(2L, "301");
    }

    @DisplayName("먼저 고른 예약을 다른 방으로 옮겨 남은 예약에도 방을 준다(충돌 시 재배정)")
    @Test
    void reassignsToFitEveryone() {
        RoomOption onlyA = room(801, STD, List.of());
        RoomOption both = room(802, STD, List.of("BATHTUB"));
        Request a = request(1, Preference.parsed(List.of("BATHTUB")), List.of(onlyA, both));
        Request b = request(2, Preference.none(), List.of(both));

        Result result = RoomAllocator.allocate(List.of(a, b));

        assertThat(result.unassignable()).isEmpty();
        assertThat(roomsOf(result)).containsEntry(1L, "801").containsEntry(2L, "802");
    }

    @DisplayName("다른 예약을 옮기면 모두 빈 방에 들어갈 때는 퇴실 전 방을 주지 않는다")
    @Test
    void movesOthersBeforeGuestStayingRoom() {
        RoomOption staying = room(1005, STD, List.of());
        RoomOption vacant = room(1006, STD, List.of());
        RoomOption oneNightOnly = room(1008, STD, List.of());
        Request oneNight = withGuestStaying(request(1, Preference.none(), List.of(staying, vacant, oneNightOnly)), 1005);
        Request twoNights = withGuestStaying(request(2, Preference.none(), List.of(staying, vacant)), 1005);

        Map<Long, String> rooms = roomsOf(RoomAllocator.allocate(List.of(oneNight, twoNights)));

        assertThat(rooms).containsEntry(1L, "1008").containsEntry(2L, "1006");
    }

    @DisplayName("빈 방이 모자랄 때만 모자란 수만큼 퇴실 전 방을 준다")
    @Test
    void usesGuestStayingRoomOnlyWhenShort() {
        List<RoomOption> rooms = List.of(room(1005, STD, List.of()), room(1006, STD, List.of()),
                room(1008, STD, List.of()));
        List<Request> requests = List.of(withGuestStaying(request(1, Preference.none(), rooms), 1005),
                withGuestStaying(request(2, Preference.none(), rooms), 1005),
                withGuestStaying(request(3, Preference.none(), rooms), 1005));

        Result result = RoomAllocator.allocate(requests);

        assertThat(result.unassignable()).isEmpty();
        assertThat(roomsOf(result).values()).containsExactlyInAnyOrder("1005", "1006", "1008");
    }

    @DisplayName("같은 점수면 층을 나눠 준다(층 몰림 방지)")
    @Test
    void spreadsFloors() {
        List<RoomOption> rooms = List.of(room(501, STD, List.of()), room(502, STD, List.of()),
                room(601, STD, List.of()), room(701, STD, List.of()));
        List<Request> requests = List.of(request(1, Preference.none(), rooms), request(2, Preference.none(), rooms),
                request(3, Preference.none(), rooms));

        Result result = RoomAllocator.allocate(requests);

        assertThat(result.allocations()).extracting(allocation -> allocation.room().room().floor())
                .doesNotHaveDuplicates();
    }

    @DisplayName("같은 타입이 없을 때만 상위 타입을 주고, 실행 안에서 남은 수를 넘지 않는다")
    @Test
    void upgradesWithinRemaining() {
        RoomOption std = room(301, STD, List.of());
        RoomOption sup1 = upgrade(401, SUP, 1);
        RoomOption sup2 = upgrade(402, SUP, 1);
        RoomOption dlx = upgrade(1001, DLX, 2);
        Map<Long, Integer> remaining = Map.of(SUP, 1, DLX, 1);
        Request first = request(1, Preference.none(), List.of(std), List.of(sup1, sup2, dlx), remaining);
        Request second = request(2, Preference.none(), List.of(std), List.of(sup1, sup2, dlx), remaining);
        Request third = request(3, Preference.none(), List.of(std), List.of(sup1, sup2, dlx), remaining);

        Result result = RoomAllocator.allocate(List.of(first, second, third));

        assertThat(roomsOf(result).values()).containsExactlyInAnyOrder("301", "401", "1001");
        assertThat(result.allocations()).filteredOn(allocation -> allocation.room().room().isUpgrade())
                .hasSize(2);
        assertThat(result.unassignable()).isEmpty();
    }

    @DisplayName("후보가 모두 차면 배정 불가로 돌려준다(UC-21 4e)")
    @Test
    void reportsUnassignable() {
        RoomOption only = room(301, STD, List.of());

        Result result = RoomAllocator.allocate(List.of(request(1, Preference.none(), List.of(only)),
                request(2, Preference.none(), List.of(only))));

        assertThat(result.allocations()).hasSize(1);
        assertThat(result.unassignable()).hasSize(1);
    }

    @DisplayName("대안은 아무에게도 주지 않은 방 가운데 점수 순 최대 2개")
    @Test
    void alternativesAreFreeRooms() {
        List<RoomOption> rooms = List.of(room(901, STD, List.of("HIGH_FLOOR")), room(902, STD, List.of()),
                room(801, STD, List.of("HIGH_FLOOR")), room(301, STD, List.of()));
        Request quiet = request(1, Preference.parsed(List.of("HIGH_FLOOR")), rooms);
        Request plain = request(2, Preference.none(), rooms);

        Result result = RoomAllocator.allocate(List.of(quiet, plain));

        Set<String> given = new HashSet<>(roomsOf(result).values());
        for (Allocation allocation : result.allocations()) {
            assertThat(allocation.alternatives()).hasSizeLessThanOrEqualTo(2)
                    .allSatisfy(alternative -> assertThat(given).doesNotContain(alternative.room().roomNo()));
        }
        Allocation quietAllocation = result.allocations().stream()
                .filter(allocation -> allocation.arrival().reservationId() == 1).findFirst().orElseThrow();
        assertThat(quietAllocation.room().matched()).containsExactly("HIGH_FLOOR");
    }

    @DisplayName("도착 20건·호실 40실을 섞어도 한 방에 두 예약이 없고, 받을 수 있는 예약은 모두 받는다")
    @Test
    void noRuleViolationOnTwentyArrivals() {
        Random random = new Random(38);
        List<RoomOption> rooms = new ArrayList<>();
        for (int floor = 3; floor <= 10; floor++) {
            for (int no = 1; no <= 5; no++) {
                List<String> features = new ArrayList<>();
                features.add(floor >= 7 ? "HIGH_FLOOR" : "LOW_FLOOR");
                features.add(no == 1 ? "NEAR_ELEVATOR" : "FAR_ELEVATOR");
                if (no == 5) {
                    features.add("CORNER");
                }
                rooms.add(room(floor * 100 + no, STD, features));
            }
        }
        List<String> tags = List.of("HIGH_FLOOR", "LOW_FLOOR", "FAR_ELEVATOR", "CORNER", "BATHTUB");
        List<Request> requests = new ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            List<RoomOption> pool = rooms.stream().filter(room -> random.nextInt(4) != 0).toList();
            Preference preference = Preference.parsed(List.of(tags.get(random.nextInt(tags.size()))));
            requests.add(request(i, preference, pool));
        }

        Result result = RoomAllocator.allocate(requests);

        assertThat(result.allocations()).hasSize(20);
        assertThat(result.allocations()).extracting(allocation -> allocation.room().room().roomId())
                .doesNotHaveDuplicates();
        Map<Long, Set<Long>> pools = requests.stream().collect(Collectors.toMap(
                request -> request.arrival().reservationId(),
                request -> request.sameType().stream().map(score -> score.room().roomId())
                        .collect(Collectors.toSet())));
        assertThat(result.allocations()).allSatisfy(allocation -> assertThat(
                pools.get(allocation.arrival().reservationId())).contains(allocation.room().room().roomId()));
    }

    private static Map<Long, String> roomsOf(Result result) {
        return result.allocations().stream().collect(Collectors.toMap(
                allocation -> allocation.arrival().reservationId(), allocation -> allocation.room().room().roomNo()));
    }

    private static Request request(long id, Preference preference, List<RoomOption> sameType) {
        return request(id, preference, sameType, List.of(), Map.of());
    }

    private static Request request(long id, Preference preference, List<RoomOption> sameType,
            List<RoomOption> upgrades, Map<Long, Integer> remaining) {
        ArrivalRequest arrival = new ArrivalRequest(id, "R261204-%04d".formatted(id), id, STD, STD,
                ARRIVAL.toLocalDate(), ARRIVAL.toLocalDate().plusDays(1), 2, null, ARRIVAL, null, null, false, 0);
        Function<RoomOption, com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomScore> score =
                room -> RoomScorer.score(arrival, preference, room);
        return new Request(arrival, preference, sameType.stream().map(score).toList(),
                upgrades.stream().map(score).toList(), remaining);
    }

    private static Request withGuestStaying(Request request, long roomId) {
        return new Request(request.arrival(), request.preference(), request.sameType().stream()
                .map(score -> score.room().roomId() == roomId ? score.asGuestStaying() : score)
                .toList(), request.upgrades(), request.upgradeRemaining());
    }

    private static RoomOption room(int roomNo, long typeId, List<String> features) {
        return new RoomOption(roomNo, String.valueOf(roomNo), roomNo / 100, "STD", features, true, null, null, 0);
    }

    private static RoomOption upgrade(int roomNo, long typeId, int rankGap) {
        return new RoomOption(roomNo, String.valueOf(roomNo), roomNo / 100, typeId == SUP ? "SUP" : "DLX", List.of(),
                true, null, typeId, rankGap);
    }
}
