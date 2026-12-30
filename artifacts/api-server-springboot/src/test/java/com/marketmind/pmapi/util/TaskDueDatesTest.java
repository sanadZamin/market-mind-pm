package com.marketmind.pmapi.util;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TaskDueDatesTest {

  @Test
  void parse_acceptsDateAndTimestamp() {
    assertEquals(LocalDate.of(2026, 12, 30), TaskDueDates.parse("2026-12-30"));
    assertEquals(LocalDate.of(2026, 12, 30), TaskDueDates.parse("2026-12-30T08:00:00Z"));
    assertNull(TaskDueDates.parse(""));
    assertNull(TaskDueDates.parse("not-a-date"));
  }
}
