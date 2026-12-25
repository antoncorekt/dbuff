package com.ako.dbuff.dao.model;

import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatKind;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Games and wins of a hero, a skill, a hero with a skill or two skills in the Windrun dump. Written
 * only by {@code scripts/windrun}, never by the app.
 */
@Entity
@Table(
    name = "windrun_stat",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uq_windrun_stat_subject",
            columnNames = {"kind", "firstId", "secondId"}),
    indexes = {
      @Index(name = "idx_windrun_stat_first", columnList = "kind, firstId"),
      @Index(name = "idx_windrun_stat_second", columnList = "kind, secondId")
    })
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WindrunStatDomain {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Enumerated(EnumType.STRING)
  private SkillStatKind kind;

  /** The hero (HERO, HERO_SKILL), the skill (SKILL) or the lower skill id of a pair. */
  private Long firstId;

  /** The skill of HERO_SKILL or the higher skill id of a pair; null otherwise. */
  private Long secondId;

  private Long games;
  private Long wins;

  /** Of HERO and SKILL rows; null for pairs and when the dump does not give it. */
  private Double avgPickPosition;
}
