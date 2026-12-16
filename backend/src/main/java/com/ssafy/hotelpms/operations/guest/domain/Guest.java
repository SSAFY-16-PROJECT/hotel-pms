package com.ssafy.hotelpms.operations.guest.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "guest")
public class Guest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 100)
    private String nameEn;

    @Column(length = 50)
    private String nameKo;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 2)
    private String nationality;

    @Column(length = 100)
    private String email;

    @Column(nullable = false, length = 30)
    private String phone;

    private String preferenceMemo;

    @Version
    private int version;

    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    public void update(String nameKo, String nameEn, String nationality, String phone, String email,
            String preferenceMemo) {
        this.nameKo = nameKo;
        this.nameEn = nameEn;
        this.nationality = nationality;
        this.phone = phone;
        this.email = email;
        this.preferenceMemo = preferenceMemo;
    }

    public void fillBlanks(String nameKo, String nameEn, String nationality, String email) {
        this.nameKo = this.nameKo == null ? nameKo : this.nameKo;
        this.nameEn = this.nameEn == null ? nameEn : this.nameEn;
        this.nationality = this.nationality == null ? nationality : this.nationality;
        this.email = this.email == null ? email : this.email;
    }
}
