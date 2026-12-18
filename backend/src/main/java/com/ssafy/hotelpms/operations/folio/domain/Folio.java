package com.ssafy.hotelpms.operations.folio.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "folio")
public class Folio {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, updatable = false)
    private long reservationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private FolioStatus status;

    private Long preauthAmount;

    private OffsetDateTime openedAt;

    private OffsetDateTime closedAt;

    // 예약 생성 때 개설(계약 ⑪, FR-B7-01)
    public static Folio open(long reservationId) {
        Folio folio = new Folio();
        folio.reservationId = reservationId;
        folio.status = FolioStatus.OPEN;
        folio.openedAt = OffsetDateTime.now();
        return folio;
    }

    public boolean isOpen() {
        return status == FolioStatus.OPEN;
    }

    // 부대 비용 카드 가승인: 금액만 기록(FR-B4-03, D-11)
    public void recordPreauth(long amount) {
        this.preauthAmount = amount;
    }

    // 체크아웃·취소·노쇼 정산 뒤 닫기(FR-B7-07)
    public void close() {
        this.status = FolioStatus.CLOSED;
        this.closedAt = OffsetDateTime.now();
    }
}
