package com.ssafy.hotelpms.operations.room.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "room")
public class Room {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 10)
    private String roomNo;

    @Column(nullable = false)
    private short floor;

    @Column(nullable = false)
    private long roomTypeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private HkStatus hkStatus;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> features = new ArrayList<>();

    private String memo;

    @Column(nullable = false)
    private boolean active;

    @Version
    private int version;

    public static Room create(String roomNo, short floor, long roomTypeId, List<String> features, String memo,
            boolean active) {
        Room room = new Room();
        room.roomNo = roomNo;
        room.floor = floor;
        room.roomTypeId = roomTypeId;
        room.hkStatus = HkStatus.DIRTY;
        room.features = new ArrayList<>(features);
        room.memo = memo;
        room.active = active;
        return room;
    }

    public void update(String roomNo, short floor, long roomTypeId, List<String> features, String memo,
            boolean active) {
        this.roomNo = roomNo;
        this.floor = floor;
        this.roomTypeId = roomTypeId;
        this.features = new ArrayList<>(features);
        this.memo = memo;
        this.active = active;
    }

    public void markDirty() {
        this.hkStatus = HkStatus.DIRTY;
    }

    public void changeHkStatus(HkStatus hkStatus) {
        this.hkStatus = hkStatus;
    }

    public void appendMemoLine(String line) {
        this.memo = memo == null || memo.isBlank() ? line : memo + "\n" + line;
    }
}
