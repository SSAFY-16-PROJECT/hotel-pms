package com.ssafy.hotelpms.operations.folio.repository;

import com.ssafy.hotelpms.operations.folio.domain.FolioItem;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FolioItemRepository extends JpaRepository<FolioItem, Long> {

    List<FolioItem> findByFolioIdOrderByBusinessDateAscIdAsc(long folioId);

    List<FolioItem> findByFolioIdInOrderByBusinessDateAscIdAsc(Collection<Long> folioIds);
}
