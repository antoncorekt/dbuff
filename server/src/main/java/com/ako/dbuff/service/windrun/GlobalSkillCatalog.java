package com.ako.dbuff.service.windrun;

import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatKind;
import java.util.List;

/** Every stored global figure of one kind, for questions that compare many rows at once. */
public interface GlobalSkillCatalog {
  /** The text of the failure when no Windrun dump is stored. */
  String NO_DUMP = "No Windrun dump is loaded, so there are no global figures";

  /** All rows of the kind; a pair has the lower skill id first. */
  List<GlobalSkillStat> all(SkillStatKind kind);
}
