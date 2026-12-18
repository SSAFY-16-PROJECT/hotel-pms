package com.ssafy.hotelpms.sales.roomtype.dto;

import com.ssafy.hotelpms.sales.roomtype.domain.RoomType;
import java.math.BigDecimal;
import java.math.RoundingMode;

public record RoomTypeResponse(
        long id,
        String code,
        String nameKo,
        String nameEn,
        int rank,
        int baseOccupancy,
        int maxOccupancy,
        String description,
        BigDecimal overbookRate,
        boolean onSale,
        int roomCount,
        int overbookAllowance,
        int version) {

    public static RoomTypeResponse of(RoomType type, int roomCount) {
        return new RoomTypeResponse(
                type.getId(),
                type.getCode(),
                type.getNameKo(),
                type.getNameEn(),
                type.getRank(),
                type.getBaseOccupancy(),
                type.getMaxOccupancy(),
                type.getDescription(),
                type.getOverbookRate(),
                type.isOnSale(),
                roomCount,
                overbookAllowance(roomCount, type.getOverbookRate()),
                type.getVersion());
    }

    public static int overbookAllowance(int roomCount, BigDecimal overbookRate) {
        return BigDecimal.valueOf(roomCount)
                .multiply(overbookRate)
                .setScale(0, RoundingMode.FLOOR)
                .intValue();
    }
}
