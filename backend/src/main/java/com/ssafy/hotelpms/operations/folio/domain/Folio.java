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

    public void recordPreauth(long amount) {
        this.preauthAmount = amount;
    }

    public void close() {
        this.status = FolioStatus.CLOSED;
        this.closedAt = OffsetDateTime.now();
    }
}
