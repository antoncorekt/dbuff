package com.ako.dbuff.service.windrun;

import java.time.LocalDate;

public record GlobalSnapshot(String patch, LocalDate snapshotDate, int topPairsPerSkill) {}
