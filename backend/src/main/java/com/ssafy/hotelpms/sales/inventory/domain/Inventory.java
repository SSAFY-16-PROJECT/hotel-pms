package com.ssafy.hotelpms.sales.inventory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "inventory")
public class Inventory {

    @EmbeddedId
    private InventoryId id;

    @Column(nullable = false)
    private short roomCount;

    @Column(nullable = false)
    private short outOfOrderCount;

    @Column(nullable = false)
    private short soldCount;

    @Column(nullable = false)
    private boolean stopSell;

    @Column(nullable = false)
    private short minStay;

    private OffsetDateTime updatedAt;
}
