package com.ssafy.hotelpms.common.setting.repository;

import com.ssafy.hotelpms.common.setting.domain.HotelSetting;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HotelSettingRepository extends JpaRepository<HotelSetting, Short> {
}
