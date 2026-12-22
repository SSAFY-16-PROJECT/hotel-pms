package com.ssafy.hotelpms.common.setting.repository;

import com.ssafy.hotelpms.common.setting.domain.HotelSetting;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HotelSettingRepository extends JpaRepository<HotelSetting, Short> {

    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE HotelSetting s SET s.currentBusinessDate = :nextDate, s.version = s.version + 1
            WHERE s.currentBusinessDate = :closingDate
            """)
    int advanceBusinessDate(@Param("closingDate") LocalDate closingDate, @Param("nextDate") LocalDate nextDate);
}
