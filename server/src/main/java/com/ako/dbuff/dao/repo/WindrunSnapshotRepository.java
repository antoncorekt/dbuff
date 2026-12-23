package com.ako.dbuff.dao.repo;

import com.ako.dbuff.dao.model.WindrunSnapshotDomain;
import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface WindrunSnapshotRepository extends Repository<WindrunSnapshotDomain, Long> {
  Optional<WindrunSnapshotDomain> findFirstByOrderByIdDesc();
}
