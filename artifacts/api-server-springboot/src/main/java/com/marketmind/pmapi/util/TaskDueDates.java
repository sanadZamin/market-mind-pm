package com.marketmind.pmapi.util;

import java.time.LocalDate;
import java.time.OffsetDateTime;

public final class TaskDueDates {
  private TaskDueDates() {}

  public static LocalDate parse(String raw) {
    if (raw == null || raw.isBlank()) return null;
    String value = raw.trim();
    try {
      if (value.length() >= 10) {
        return LocalDate.parse(value.substring(0, 10));
      }
    } catch (Exception ignored) {
      // fallback below
    }
    try {
      return OffsetDateTime.parse(value).toLocalDate();
    } catch (Exception ignored) {
      return null;
    }
  }

  public static String format(String raw) {
    LocalDate d = parse(raw);
    return d == null ? "unknown" : d.toString();
  }
}
