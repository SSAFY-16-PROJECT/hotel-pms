package com.ssafy.hotelpms.operations.folio.repository;

import com.ssafy.hotelpms.operations.folio.domain.FolioItem;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FolioItemRepository extends JpaRepository<FolioItem, Long> {

    // 화면 순서: 영업일 순, 같은 날은 id 순
    List<FolioItem> findByFolioIdOrderByBusinessDateAscIdAsc(long folioId);

    List<FolioItem> findByFolioIdInOrderByBusinessDateAscIdAsc(Collection<Long> folioIds);
}
