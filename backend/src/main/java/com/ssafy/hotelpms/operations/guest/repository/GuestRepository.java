package com.ssafy.hotelpms.operations.guest.repository;

import com.ssafy.hotelpms.operations.guest.domain.Guest;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GuestRepository extends JpaRepository<Guest, Long> {

    // 동시 생성 대비: 제약 위반 없이 기존 행 유지
    @Query(value = """
            INSERT INTO guest (name_ko, name_en, nationality, email, phone, version, created_at)
            VALUES (:nameKo, :nameEn, :nationality, :email, :phone, 0, now())
            ON CONFLICT (phone) DO NOTHING
            RETURNING id
            """, nativeQuery = true)
    List<Long> insertIfAbsent(@Param("nameKo") String nameKo, @Param("nameEn") String nameEn,
            @Param("nationality") String nationality, @Param("email") String email,
            @Param("phone") String phone);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT g FROM Guest g WHERE g.phone = :phone")
    Optional<Guest> findByPhoneForUpdate(@Param("phone") String phone);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT g FROM Guest g WHERE g.id = :id")
    Optional<Guest> findByIdForUpdate(@Param("id") long id);

    boolean existsByPhoneAndIdNot(String phone, long id);

    @Query(value = """
            SELECT g.* FROM guest g
            WHERE g.name_ko LIKE :textPattern
               OR lower(g.name_en) LIKE lower(:textPattern)
               OR lower(g.email) LIKE lower(:textPattern)
               OR g.phone LIKE :phonePattern
            ORDER BY g.id DESC
            """,
            countQuery = """
            SELECT count(*) FROM guest g
            WHERE g.name_ko LIKE :textPattern
               OR lower(g.name_en) LIKE lower(:textPattern)
               OR lower(g.email) LIKE lower(:textPattern)
               OR g.phone LIKE :phonePattern
            """,
            nativeQuery = true)
    Page<Guest> search(@Param("textPattern") String textPattern, @Param("phonePattern") String phonePattern,
            Pageable pageable);
}
