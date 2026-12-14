package com.ssafy.hotelpms.common.setting.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

@Entity
@Table(name = "hotel_setting")
public class HotelSetting {

    public static final short ID = 1;

    @Id
    private Short id;

    @Column(nullable = false, length = 20)
    private String hotelCode;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false)
    private LocalDate currentBusinessDate;

    @Column(nullable = false)
    private LocalTime checkInTime;

    @Column(nullable = false)
    private LocalTime checkOutTime;

    @Column(nullable = false)
    private LocalTime nightAuditTime;

    @Version
    private int version;

    private OffsetDateTime updatedAt;

    protected HotelSetting() {
    }

    public void update(String name, LocalTime checkInTime, LocalTime checkOutTime, LocalTime nightAuditTime) {
        this.name = name;
        this.checkInTime = checkInTime;
        this.checkOutTime = checkOutTime;
        this.nightAuditTime = nightAuditTime;
        this.updatedAt = OffsetDateTime.now();
    }

    public Short getId() {
        return id;
    }

    public String getHotelCode() {
        return hotelCode;
    }

    public String getName() {
        return name;
    }

    public LocalDate getCurrentBusinessDate() {
        return currentBusinessDate;
    }

    public LocalTime getCheckInTime() {
        return checkInTime;
    }

    public LocalTime getCheckOutTime() {
        return checkOutTime;
    }

    public LocalTime getNightAuditTime() {
        return nightAuditTime;
    }

    public int getVersion() {
        return version;
    }
}
