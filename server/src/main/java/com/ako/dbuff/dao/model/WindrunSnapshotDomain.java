package com.ako.dbuff.dao.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The latest Windrun dump loaded by {@code scripts/windrun}: one row, written only by the script,
 * never by the app.
 */
@Entity
@Table(name = "windrun_snapshot")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WindrunSnapshotDomain {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(length = 64)
  private String patch;

  private LocalDate snapshotDate;
  private LocalDateTime importedAt;
  private Integer topPairsPerSkill;
  private Integer minPairGames;
  private Integer skillRows;
  private Integer heroRows;
  private Integer pairRows;
  private Integer skippedRows;
}
