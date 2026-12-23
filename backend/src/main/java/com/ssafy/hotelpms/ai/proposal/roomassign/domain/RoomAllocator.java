package com.ssafy.hotelpms.ai.proposal.roomassign.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
        assign(Request::vacantSameType);
        assign(Request::sameType);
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

    private void assign(PoolOf poolOf) {
        greedy(requests, poolOf, false);
        requests.stream()
                .filter(request -> !chosen.containsKey(request.id()))
                .forEach(request -> reassign(request, poolOf, new HashSet<>()));
    }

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

    private boolean reassign(Request request, PoolOf poolOf, Set<Long> visited) {
        for (RoomScore room : poolOf.pool(request)) {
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
            if (reassign(holder, poolOf, visited)) {
                take(request, room);
                return true;
            }
            take(holder, held);
        }
        return false;
    }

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

    private int objective() {
        int sum = chosen.values().stream().mapToInt(RoomScore::score).sum();
        int crowding = floorCounts.values().stream().mapToInt(count -> count * (count - 1) / 2).sum();
        return sum - RoomScorer.PER_SAME_FLOOR * crowding;
    }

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

        List<RoomScore> vacantSameType() {
            return sameType.stream().filter(room -> room.readiness() != RoomScore.Readiness.GUEST_STAYING).toList();
        }
    }

    public record Allocation(ArrivalRequest arrival, Preference preference, RoomScore room,
            List<RoomScore> alternatives) {
    }

    public record Result(List<Allocation> allocations, List<ArrivalRequest> unassignable) {
    }
}
