package com.ssafy.hotelpms.sales.roomtype.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "room_type")
public class RoomType {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 10)
    private String code;

    @Column(nullable = false, unique = true)
    private short rank;

    @Column(nullable = false, length = 50)
    private String nameKo;

    @Column(nullable = false, length = 50)
    private String nameEn;

    @Column(nullable = false)
    private short baseOccupancy;

    @Column(nullable = false)
    private short maxOccupancy;

    private String description;

    @Column(nullable = false, precision = 4, scale = 3)
    private BigDecimal overbookRate;

    @Column(nullable = false)
    private boolean onSale;

    @Version
    private int version;

    public static RoomType create(String code, short rank, String nameKo, String nameEn, short baseOccupancy,
            short maxOccupancy, String description, BigDecimal overbookRate, boolean onSale) {
        RoomType type = new RoomType();
        type.code = code;
        type.rank = rank;
        type.nameKo = nameKo;
        type.nameEn = nameEn;
        type.baseOccupancy = baseOccupancy;
        type.maxOccupancy = maxOccupancy;
        type.description = description;
        type.overbookRate = overbookRate;
        type.onSale = onSale;
        return type;
    }

    public void update(String nameKo, String nameEn, short rank, short baseOccupancy, short maxOccupancy,
            String description, BigDecimal overbookRate, boolean onSale) {
        this.nameKo = nameKo;
        this.nameEn = nameEn;
        this.rank = rank;
        this.baseOccupancy = baseOccupancy;
        this.maxOccupancy = maxOccupancy;
        this.description = description;
        this.overbookRate = overbookRate;
        this.onSale = onSale;
    }
}
