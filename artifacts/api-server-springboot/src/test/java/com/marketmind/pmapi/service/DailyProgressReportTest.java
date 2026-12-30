package com.marketmind.pmapi.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DailyProgressReportTest {

  @Test
  void build_computesProgressStatusAndDueBuckets() {
    LocalDate today = LocalDate.of(2026, 12, 30);
    DailyProgressReport.Snapshot snapshot = DailyProgressReport.build(
        List.of(
            new DailyProgressReport.ProjectRow(1, "Alpha", "active"),
            new DailyProgressReport.ProjectRow(2, "Beta", "completed")
        ),
        List.of(
            new DailyProgressReport.TaskRow(10, "Late", 1, "in_progress", "2026-12-28", "high"),
            new DailyProgressReport.TaskRow(11, "Soon", 1, "todo", "2026-12-31", "medium"),
            new DailyProgressReport.TaskRow(12, "Done late", 1, "done", "2026-12-01", "low"),
            new DailyProgressReport.TaskRow(20, "Finished", 2, "done", "2026-12-20", "medium")
        ),
        today
    );

    assertEquals(4, snapshot.totalTasks());
    assertEquals(2, snapshot.doneTasks());
    assertEquals(2, snapshot.openTasks());
    assertEquals(50, snapshot.progressPct());
    assertEquals(1, snapshot.statusCounts().get("todo"));
    assertEquals(1, snapshot.statusCounts().get("in_progress"));
    assertEquals(2, snapshot.statusCounts().get("done"));
    assertEquals(1, snapshot.overdueTasks().size());
    assertEquals("Late", snapshot.overdueTasks().get(0).title());
    assertEquals(1, snapshot.dueThisWeekTasks().size());
    assertEquals("Soon", snapshot.dueThisWeekTasks().get(0).title());
    assertEquals(1, snapshot.projects().get(0).overdueCount());
    assertEquals(33, snapshot.projects().get(0).progressPct());
    assertEquals(100, snapshot.projects().get(1).progressPct());
  }

  @Test
  void html_includesProgressAndEscapesTitles() {
    DailyProgressReport.Snapshot snapshot = DailyProgressReport.build(
        List.of(new DailyProgressReport.ProjectRow(1, "Alpha <script>", "active")),
        List.of(new DailyProgressReport.TaskRow(10, "Fix <b>login</b>", 1, "todo", "2026-12-01", "urgent")),
        LocalDate.of(2026, 12, 30)
    );

    String html = DailyProgressReport.html(
        snapshot,
        "",
        "https://example.com/pm/dashboard",
        "https://example.com/pm/projects/"
    );

    assertTrue(html.contains("0% complete"));
    assertTrue(html.contains("Alpha &lt;script&gt;"));
    assertTrue(html.contains("Fix &lt;b&gt;login&lt;/b&gt;"));
    assertTrue(html.contains("https://example.com/pm/dashboard"));
    assertTrue(DailyProgressReport.subject(snapshot).contains("1 open"));
  }
}
