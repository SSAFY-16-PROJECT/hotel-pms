package com.ssafy.hotelpms.ai.proposal.roomassign.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

// ⑤ 배분(FR-AI1-05): 겹치지 않게 예약마다 호실 하나
// 1) 같은 타입: 점수 큰 쌍부터 탐욕 → 남은 예약은 이미 받은 예약을 다른 방으로 옮겨 자리를 만듦(재배정)
//    → 맞바꾸기·빈 방으로 옮기기로 점수 합을 올림
// 2) 같은 타입이 없는 예약만 상위 타입(업그레이드). 실행 안에서 타입별 남은 수를 넘지 않음
// 3) 그래도 없으면 배정 불가(UC-21 4e)
public final class RoomAllocator {

    private static final int MAX_IMPROVE_ROUNDS = 20;
    private static final int MAX_ALTERNATIVES = 2;

    private final List<Request> requests;
    private final Map<Long, RoomScore> chosen = new LinkedHashMap<>();
    private final Map<Long, Long> holderByRoom = new HashMap<>();
    private final Map<Integer, Integer> floorCounts = new HashMap<>();
    private final Map<Long, Integer> upgradesByType = new HashMap<>();

    private RoomAllocator(List<Request> requests) {
        this.requests = requests.stream()
                .sorted(Comparator.comparing(request -> request.arrival().reservationNo()))
                .toList();
    }

    public static Result allocate(List<Request> requests) {
        return new RoomAllocator(requests).run();
    }

    private Result run() {
        greedy(requests, Request::sameType, false);
        requests.stream()
                .filter(request -> !chosen.containsKey(request.id()))
                .forEach(request -> reassign(request, new HashSet<>()));
        improve();
        greedy(requests.stream().filter(request -> !chosen.containsKey(request.id())).toList(),
                Request::upgrades, true);

        List<Allocation> allocations = new ArrayList<>();
        List<ArrivalRequest> unassignable = new ArrayList<>();
        for (Request request : requests) {
            RoomScore room = chosen.get(request.id());
            if (room == null) {
                unassignable.add(request.arrival());
            } else {
                allocations.add(new Allocation(request.arrival(), request.preference(), room,
                        alternatives(request, room)));
            }
        }
        return new Result(allocations, unassignable);
    }

    // 모든 (예약, 빈 방) 가운데 지금 점수(층 몰림 감점 포함)가 가장 큰 쌍부터
    private void greedy(List<Request> targets, PoolOf poolOf, boolean isUpgrade) {
        while (true) {
            Request bestRequest = null;
            RoomScore bestRoom = null;
            int bestScore = Integer.MIN_VALUE;
            for (Request request : targets) {
                if (chosen.containsKey(request.id())) {
                    continue;
                }
                for (RoomScore room : poolOf.pool(request)) {
                    if (!isFree(room) || (isUpgrade && !hasUpgradeLeft(request, room))) {
                        continue;
                    }
                    int score = room.score() - RoomScorer.PER_SAME_FLOOR * floorCount(room);
                    if (score > bestScore) {
                        bestRequest = request;
                        bestRoom = room;
                        bestScore = score;
                    }
                }
            }
            if (bestRequest == null) {
                return;
            }
            take(bestRequest, bestRoom);
        }
    }

    // 재배정: 방을 가진 예약을 그 예약의 다른 방으로 옮길 수 있으면 옮기고 그 방을 줌(증가 경로)
    private boolean reassign(Request request, Set<Long> visited) {
        for (RoomScore room : request.sameType()) {
            if (!visited.add(room.room().roomId())) {
                continue;
            }
            Long holderId = holderByRoom.get(room.room().roomId());
            Request holder = holderId == null ? null : find(holderId);
            if (holder == null) {
                take(request, room);
                return true;
            }
            RoomScore held = chosen.get(holderId);
            release(holder);
            if (reassign(holder, visited)) {
                take(request, room);
                return true;
            }
            take(holder, held);
        }
        return false;
    }

    // 같은 타입 배정끼리 맞바꾸기, 빈 같은 타입 방으로 옮기기. 점수 합(층 몰림 감점 포함)이 오를 때만
    private void improve() {
        for (int round = 0; round < MAX_IMPROVE_ROUNDS; round++) {
            boolean isChanged = false;
            List<Request> assigned = requests.stream().filter(request -> chosen.containsKey(request.id())).toList();
            for (int i = 0; i < assigned.size(); i++) {
                for (int j = i + 1; j < assigned.size(); j++) {
                    isChanged |= trySwap(assigned.get(i), assigned.get(j));
                }
            }
            for (Request request : assigned) {
                isChanged |= tryMove(request);
            }
            if (!isChanged) {
                return;
            }
        }
    }

    private boolean trySwap(Request a, Request b) {
        RoomScore roomA = chosen.get(a.id());
        RoomScore roomB = chosen.get(b.id());
        RoomScore aOnB = scoreIn(a, roomB.room().roomId());
        RoomScore bOnA = scoreIn(b, roomA.room().roomId());
        if (aOnB == null || bOnA == null || aOnB.score() + bOnA.score() <= roomA.score() + roomB.score()) {
            return false;
        }
        release(a);
        release(b);
        take(a, aOnB);
        take(b, bOnA);
        return true;
    }

    private boolean tryMove(Request request) {
        RoomScore current = chosen.get(request.id());
        int before = objective();
        for (RoomScore room : request.sameType()) {
            if (!isFree(room)) {
                continue;
            }
            release(request);
            take(request, room);
            if (objective() > before) {
                return true;
            }
            release(request);
            take(request, current);
        }
        return false;
    }

    // 점수 합 − 층마다 같은 층 쌍의 수 × 감점
    private int objective() {
        int sum = chosen.values().stream().mapToInt(RoomScore::score).sum();
        int crowding = floorCounts.values().stream().mapToInt(count -> count * (count - 1) / 2).sum();
        return sum - RoomScorer.PER_SAME_FLOOR * crowding;
    }

    // 대안: 아무에게도 주지 않은 방 가운데 점수 순 최대 2개. 받은 방과 같은 종류(같은 타입/업그레이드)에서
    private List<RoomScore> alternatives(Request request, RoomScore room) {
        List<RoomScore> pool = room.room().isUpgrade() ? request.upgrades() : request.sameType();
        return pool.stream()
                .filter(this::isFree)
                .filter(other -> !room.room().isUpgrade() || hasUpgradeLeft(request, other)
                        || other.room().upgradeTypeId().equals(room.room().upgradeTypeId()))
                .sorted(Comparator.comparingInt(RoomScore::score).reversed())
                .limit(MAX_ALTERNATIVES)
                .toList();
    }

    private boolean hasUpgradeLeft(Request request, RoomScore room) {
        Long typeId = room.room().upgradeTypeId();
        int remaining = request.upgradeRemaining().getOrDefault(typeId, 0);
        return upgradesByType.getOrDefault(typeId, 0) < remaining;
    }

    private void take(Request request, RoomScore room) {
        chosen.put(request.id(), room);
        holderByRoom.put(room.room().roomId(), request.id());
        floorCounts.merge(room.room().floor(), 1, Integer::sum);
        if (room.room().isUpgrade() && !room.room().upgradeTypeId().equals(request.arrival().roomTypeId())) {
            upgradesByType.merge(room.room().upgradeTypeId(), 1, Integer::sum);
        }
    }

    private void release(Request request) {
        RoomScore room = chosen.remove(request.id());
        holderByRoom.remove(room.room().roomId());
        floorCounts.merge(room.room().floor(), -1, Integer::sum);
        if (room.room().isUpgrade() && !room.room().upgradeTypeId().equals(request.arrival().roomTypeId())) {
            upgradesByType.merge(room.room().upgradeTypeId(), -1, Integer::sum);
        }
    }

    private boolean isFree(RoomScore room) {
        return !holderByRoom.containsKey(room.room().roomId());
    }

    private int floorCount(RoomScore room) {
        return floorCounts.getOrDefault(room.room().floor(), 0);
    }

    private Request find(long reservationId) {
        return requests.stream().filter(request -> request.id() == reservationId).findFirst().orElse(null);
    }

    private static RoomScore scoreIn(Request request, long roomId) {
        return request.sameType().stream()
                .filter(room -> room.room().roomId() == roomId)
                .findFirst()
                .orElse(null);
    }

    @FunctionalInterface
    private interface PoolOf {

        List<RoomScore> pool(Request request);
    }

    // 예약 하나의 입력: 같은 타입 후보, 상위 타입 후보(점수 매긴 것), 상위 타입별 남은 수
    public record Request(ArrivalRequest arrival, Preference preference, List<RoomScore> sameType,
            List<RoomScore> upgrades, Map<Long, Integer> upgradeRemaining) {

        public Request {
            sameType = sameType.stream().sorted(Comparator.comparingInt(RoomScore::score).reversed()).toList();
            upgrades = upgrades.stream().sorted(Comparator.comparingInt(RoomScore::score).reversed()).toList();
            upgradeRemaining = Map.copyOf(upgradeRemaining);
        }

        long id() {
            return arrival.reservationId();
        }
    }

    public record Allocation(ArrivalRequest arrival, Preference preference, RoomScore room,
            List<RoomScore> alternatives) {
    }

    public record Result(List<Allocation> allocations, List<ArrivalRequest> unassignable) {
    }
}
