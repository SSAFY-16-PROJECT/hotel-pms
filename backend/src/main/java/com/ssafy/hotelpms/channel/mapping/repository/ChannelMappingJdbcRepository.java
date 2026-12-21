package com.ssafy.hotelpms.channel.mapping.repository;

import com.ssafy.hotelpms.channel.mapping.domain.ChannelMappingStatus;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class ChannelMappingJdbcRepository {

    private final JdbcTemplate jdbcTemplate;

    public Optional<MappingRow> findByProductCode(String productCode) {
        return jdbcTemplate.query("""
                SELECT room_type_id, rate_plan_id, status
                FROM channel_mapping
                WHERE ota_product_code = ?
                """, (rs, rowNum) -> new MappingRow(
                        rs.getObject("room_type_id", Long.class),
                        rs.getObject("rate_plan_id", Long.class),
                        ChannelMappingStatus.valueOf(rs.getString("status"))),
                productCode).stream().findFirst();
    }

    public void insertUnmappedIfAbsent(String productCode) {
        jdbcTemplate.update("""
                INSERT INTO channel_mapping (ota_product_code, status)
                VALUES (?, 'UNMAPPED')
                ON CONFLICT (ota_product_code) DO NOTHING
                """, productCode);
    }

    public record MappingRow(Long roomTypeId, Long ratePlanId, ChannelMappingStatus status) {
    }
}
