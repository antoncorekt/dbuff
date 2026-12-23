package com.ako.dbuff.service.windrun;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Bound from {@code windrun.*}. */
@Data
@Configuration
@ConfigurationProperties(prefix = "windrun")
public class WindrunProperties {
  static final int MIN_PARTNERS = 1;
  static final int MAX_PARTNERS = 10;

  /** How many best partners the answer for a skill lists. */
  private int bestPartnersShown = 3;

  @PostConstruct
  void validate() {
    if (bestPartnersShown < MIN_PARTNERS || bestPartnersShown > MAX_PARTNERS) {
      throw new IllegalStateException(
          "windrun.best-partners-shown must be "
              + MIN_PARTNERS
              + " to "
              + MAX_PARTNERS
              + ", not "
              + bestPartnersShown);
    }
  }
}
