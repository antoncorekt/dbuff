package com.ako.dbuff.dao.repo;

import com.ako.dbuff.dao.model.WindrunStatDomain;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatKind;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface WindrunStatRepository extends Repository<WindrunStatDomain, Long> {
  Optional<WindrunStatDomain> findByKindAndFirstIdAndSecondId(
      SkillStatKind kind, Long firstId, Long secondId);

  Optional<WindrunStatDomain> findByKindAndFirstIdAndSecondIdIsNull(
      SkillStatKind kind, Long firstId);

  List<WindrunStatDomain> findByKind(SkillStatKind kind);

  @Query(
      "select s from WindrunStatDomain s where s.kind = :kind"
          + " and (s.firstId = :skillId or s.secondId = :skillId)")
  List<WindrunStatDomain> findPairsHolding(
      @Param("kind") SkillStatKind kind, @Param("skillId") Long skillId);
}
