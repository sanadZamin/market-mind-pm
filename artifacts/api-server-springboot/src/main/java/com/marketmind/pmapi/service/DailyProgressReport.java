package com.marketmind.pmapi.service;

import com.marketmind.pmapi.util.TaskDueDates;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the weekday progress / task-status snapshot used by the daily email.
 */
public final class DailyProgressReport {
  static final int LIST_LIMIT = 25;

  private DailyProgressReport() {}

  public record ProjectRow(int id, String name, String status) {}

  public record TaskRow(
      int id,
      String title,
      int projectId,
      String status,
      String dueDate,
      String priority
  ) {}

  public record ProjectProgress(
      int id,
      String name,
      String status,
      int taskCount,
      int completedTaskCount,
      int overdueCount,
      int progressPct
  ) {}

  public record ListedTask(
      int id,
      String title,
      int projectId,
      String projectName,
      String status,
      String dueDate,
      String priority
  ) {}

  public record Snapshot(
      LocalDate reportDate,
      int totalProjects,
      int activeProjects,
      int archivedProjects,
      int completedProjects,
      int totalTasks,
      int doneTasks,
      int openTasks,
      int progressPct,
      Map<String, Integer> statusCounts,
      List<ProjectProgress> projects,
      List<ListedTask> overdueTasks,
      List<ListedTask> dueThisWeekTasks
  ) {}

  public static Snapshot build(List<ProjectRow> projects, List<TaskRow> tasks, LocalDate today) {
    Map<Integer, ProjectRow> projectById = new LinkedHashMap<>();
    int active = 0;
    int archived = 0;
    int completed = 0;
    for (ProjectRow p : projects) {
      projectById.put(p.id(), p);
      String status = p.status() == null ? "" : p.status();
      switch (status) {
        case "archived" -> archived++;
        case "completed" -> completed++;
        default -> active++;
      }
    }

    Map<String, Integer> statusCounts = new LinkedHashMap<>();
    statusCounts.put("todo", 0);
    statusCounts.put("in_progress", 0);
    statusCounts.put("in_review", 0);
    statusCounts.put("done", 0);

    Map<Integer, int[]> projectCounts = new LinkedHashMap<>();
    for (ProjectRow p : projects) {
      projectCounts.put(p.id(), new int[] {0, 0, 0}); // total, done, overdue
    }

    List<ListedTask> overdue = new ArrayList<>();
    List<ListedTask> dueThisWeek = new ArrayList<>();
    LocalDate weekEnd = today.plusDays(7);

    int doneTasks = 0;
    for (TaskRow t : tasks) {
      String status = t.status() == null ? "todo" : t.status();
      statusCounts.merge(status, 1, Integer::sum);
      if ("done".equals(status)) doneTasks++;

      int[] counts = projectCounts.computeIfAbsent(t.projectId(), id -> new int[] {0, 0, 0});
      counts[0]++;
      if ("done".equals(status)) counts[1]++;

      LocalDate due = TaskDueDates.parse(t.dueDate());
      boolean open = !"done".equals(status);
      if (open && due != null && due.isBefore(today)) {
        counts[2]++;
        overdue.add(toListed(t, projectById));
      } else if (open && due != null && !due.isBefore(today) && !due.isAfter(weekEnd)) {
        dueThisWeek.add(toListed(t, projectById));
      }
    }

    overdue.sort(listedByDueThenId());
    dueThisWeek.sort(listedByDueThenId());

    List<ProjectProgress> projectProgress = new ArrayList<>();
    for (ProjectRow p : projects) {
      int[] counts = projectCounts.getOrDefault(p.id(), new int[] {0, 0, 0});
      int pct = counts[0] > 0 ? Math.round((counts[1] * 100f) / counts[0]) : 0;
      projectProgress.add(new ProjectProgress(
          p.id(),
          blankToFallback(p.name(), "Project #" + p.id()),
          p.status() == null ? "active" : p.status(),
          counts[0],
          counts[1],
          counts[2],
          pct
      ));
    }
    projectProgress.sort(Comparator
        .comparingInt((ProjectProgress p) -> statusRank(p.status()))
        .thenComparing(ProjectProgress::name, String.CASE_INSENSITIVE_ORDER));

    int totalTasks = tasks.size();
    int progressPct = totalTasks > 0 ? Math.round((doneTasks * 100f) / totalTasks) : 0;

    return new Snapshot(
        today,
        projects.size(),
        active,
        archived,
        completed,
        totalTasks,
        doneTasks,
        totalTasks - doneTasks,
        progressPct,
        statusCounts,
        projectProgress,
        overdue,
        dueThisWeek
    );
  }

  public static String subject(Snapshot snapshot) {
    return "Daily progress report — " + snapshot.progressPct() + "% complete, "
        + snapshot.openTasks() + " open";
  }

  public static String html(Snapshot snapshot, String logoImgTag, String dashboardUrl, String projectUrlPrefix) {
    StringBuilder projectsHtml = new StringBuilder();
    if (snapshot.projects().isEmpty()) {
      projectsHtml.append("<p style=\"margin:8px 0 0 0;color:#5d7c73;\">No projects yet.</p>");
    } else {
      projectsHtml.append("<table style=\"width:100%;border-collapse:collapse;margin-top:8px;font-size:13px;\">")
          .append("<tr style=\"text-align:left;color:#36584f;\">")
          .append("<th style=\"padding:6px 4px;border-bottom:1px solid #d8ebe4;\">Project</th>")
          .append("<th style=\"padding:6px 4px;border-bottom:1px solid #d8ebe4;\">Status</th>")
          .append("<th style=\"padding:6px 4px;border-bottom:1px solid #d8ebe4;\">Progress</th>")
          .append("<th style=\"padding:6px 4px;border-bottom:1px solid #d8ebe4;\">Overdue</th>")
          .append("</tr>");
      for (ProjectProgress p : snapshot.projects()) {
        String href = escapeHtmlAttr(projectUrlPrefix + p.id());
        projectsHtml.append("<tr>")
            .append("<td style=\"padding:6px 4px;border-bottom:1px solid #eef6f2;\"><a href=\"")
            .append(href)
            .append("\" style=\"color:#065f46;text-decoration:none;font-weight:600;\">")
            .append(escapeHtml(p.name()))
            .append("</a></td>")
            .append("<td style=\"padding:6px 4px;border-bottom:1px solid #eef6f2;\">")
            .append(escapeHtml(labelStatus(p.status())))
            .append("</td>")
            .append("<td style=\"padding:6px 4px;border-bottom:1px solid #eef6f2;\">")
            .append(p.progressPct()).append("% (")
            .append(p.completedTaskCount()).append("/").append(p.taskCount()).append(")")
            .append("</td>")
            .append("<td style=\"padding:6px 4px;border-bottom:1px solid #eef6f2;\">")
            .append(p.overdueCount())
            .append("</td>")
            .append("</tr>");
      }
      projectsHtml.append("</table>");
    }

    return ""
        + "<div style=\"font-family: Arial, sans-serif; background:#f3faf7; padding:20px;\">"
        + "<div style=\"max-width:680px;margin:0 auto;background:#ffffff;border-radius:16px;padding:18px;\">"
        + "<div style=\"display:flex;align-items:center;gap:14px;\">" + nullToEmpty(logoImgTag)
        + "<div><h2 style=\"margin:0 0 2px 0; color:#065f46;\">Market Mind Daily Progress</h2>"
        + "<div style=\"font-size:12px;color:#047857;\">" + escapeHtml(snapshot.reportDate().toString())
        + "</div></div></div>"
        + "<p style=\"margin:14px 0 0 0;line-height:1.5;\">Here is today's workspace progress and task status.</p>"
        + section("Overall progress",
            "<p style=\"margin:8px 0 0 0;font-size:22px;font-weight:700;color:#065f46;\">"
                + snapshot.progressPct() + "% complete</p>"
                + "<p style=\"margin:6px 0 0 0;font-size:13px;color:#36584f;\">"
                + snapshot.doneTasks() + " done · " + snapshot.openTasks() + " open · "
                + snapshot.totalTasks() + " total tasks</p>"
                + "<p style=\"margin:6px 0 0 0;font-size:13px;color:#36584f;\">"
                + snapshot.activeProjects() + " active · " + snapshot.completedProjects()
                + " completed · " + snapshot.archivedProjects() + " archived projects</p>"
                + statusPills(snapshot.statusCounts()))
        + section("Projects", projectsHtml.toString())
        + section("Overdue tasks", taskListHtml(snapshot.overdueTasks(), projectUrlPrefix, "No overdue tasks."))
        + section("Due this week", taskListHtml(snapshot.dueThisWeekTasks(), projectUrlPrefix, "No tasks due in the next 7 days."))
        + "<div style=\"margin-top:16px;\">"
        + "<a href=\"" + escapeHtmlAttr(dashboardUrl) + "\" style=\"display:inline-block;padding:10px 16px;background:#10b981;color:#000;text-decoration:none;border-radius:10px;font-weight:700;\">Open dashboard</a>"
        + "</div>"
        + "<div style=\"margin-top:18px;font-size:12px;color:#5d7c73;\">This is an automated weekday report from Market Mind.</div>"
        + "</div></div>";
  }

  public static String text(Snapshot snapshot, String dashboardUrl) {
    StringBuilder sb = new StringBuilder();
    sb.append("Market Mind Daily Progress\n");
    sb.append(snapshot.reportDate()).append("\n\n");
    sb.append("Overall: ").append(snapshot.progressPct()).append("% complete\n");
    sb.append(snapshot.doneTasks()).append(" done, ")
        .append(snapshot.openTasks()).append(" open, ")
        .append(snapshot.totalTasks()).append(" total tasks\n");
    sb.append("Projects: ").append(snapshot.activeProjects()).append(" active, ")
        .append(snapshot.completedProjects()).append(" completed, ")
        .append(snapshot.archivedProjects()).append(" archived\n");
    sb.append("Status: todo ").append(count(snapshot, "todo"))
        .append(", in progress ").append(count(snapshot, "in_progress"))
        .append(", in review ").append(count(snapshot, "in_review"))
        .append(", done ").append(count(snapshot, "done")).append("\n\n");

    sb.append("Projects:\n");
    if (snapshot.projects().isEmpty()) {
      sb.append("- No projects yet.\n");
    } else {
      for (ProjectProgress p : snapshot.projects()) {
        sb.append("- ").append(p.name()).append(" [").append(labelStatus(p.status())).append("]: ")
            .append(p.progressPct()).append("% (")
            .append(p.completedTaskCount()).append("/").append(p.taskCount()).append("), overdue ")
            .append(p.overdueCount()).append("\n");
      }
    }

    sb.append("\nOverdue tasks:\n");
    appendTextTasks(sb, snapshot.overdueTasks(), "No overdue tasks.");
    sb.append("\nDue this week:\n");
    appendTextTasks(sb, snapshot.dueThisWeekTasks(), "No tasks due in the next 7 days.");
    sb.append("\nOpen dashboard: ").append(dashboardUrl).append("\n");
    return sb.toString();
  }

  static String escapeHtml(String value) {
    if (value == null) return "";
    return value.replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;");
  }

  private static String escapeHtmlAttr(String value) {
    return escapeHtml(value);
  }

  private static ListedTask toListed(TaskRow t, Map<Integer, ProjectRow> projectById) {
    ProjectRow p = projectById.get(t.projectId());
    String projectName = p == null
        ? "Project #" + t.projectId()
        : blankToFallback(p.name(), "Project #" + t.projectId());
    return new ListedTask(
        t.id(),
        blankToFallback(t.title(), "(untitled)"),
        t.projectId(),
        projectName,
        t.status() == null ? "todo" : t.status(),
        t.dueDate(),
        t.priority() == null ? "medium" : t.priority()
    );
  }

  private static Comparator<ListedTask> listedByDueThenId() {
    return Comparator
        .comparing((ListedTask t) -> {
          LocalDate d = TaskDueDates.parse(t.dueDate());
          return d == null ? LocalDate.MAX : d;
        })
        .thenComparingInt(ListedTask::id);
  }

  private static int statusRank(String status) {
    if ("active".equals(status)) return 0;
    if ("completed".equals(status)) return 1;
    if ("archived".equals(status)) return 2;
    return 3;
  }

  private static String section(String title, String body) {
    return "<div style=\"margin-top:14px;border:1px solid #d8ebe4;border-radius:12px;padding:12px;\">"
        + "<div style=\"font-size:12px;font-weight:700;color:#36584f;text-transform:uppercase;letter-spacing:.04em;\">"
        + escapeHtml(title) + "</div>"
        + body
        + "</div>";
  }

  private static String statusPills(Map<String, Integer> statusCounts) {
    return "<p style=\"margin:10px 0 0 0;font-size:13px;color:#36584f;\">"
        + "To do " + countMap(statusCounts, "todo")
        + " · In progress " + countMap(statusCounts, "in_progress")
        + " · In review " + countMap(statusCounts, "in_review")
        + " · Done " + countMap(statusCounts, "done")
        + "</p>";
  }

  private static String taskListHtml(List<ListedTask> tasks, String projectUrlPrefix, String emptyMessage) {
    if (tasks.isEmpty()) {
      return "<p style=\"margin:8px 0 0 0;color:#5d7c73;\">" + escapeHtml(emptyMessage) + "</p>";
    }
    StringBuilder sb = new StringBuilder();
    sb.append("<ul style=\"margin:10px 0 0 18px;padding:0;\">");
    int shown = Math.min(LIST_LIMIT, tasks.size());
    for (int i = 0; i < shown; i++) {
      ListedTask t = tasks.get(i);
      String href = escapeHtmlAttr(projectUrlPrefix + t.projectId() + "?taskId=" + t.id());
      sb.append("<li style=\"margin:0;padding:0 0 6px 0;\">")
          .append("<a href=\"").append(href).append("\" style=\"color:#065f46;text-decoration:none;\">")
          .append(escapeHtml(t.projectName())).append(" — ").append(escapeHtml(t.title()))
          .append("</a>")
          .append(" <span style=\"color:#5d7c73;\">(")
          .append(escapeHtml(labelStatus(t.status())))
          .append(", due ").append(escapeHtml(TaskDueDates.format(t.dueDate())))
          .append(")</span></li>");
    }
    sb.append("</ul>");
    if (tasks.size() > LIST_LIMIT) {
      sb.append("<p style=\"margin:4px 0 0 0;font-size:12px;color:#5d7c73;\">and ")
          .append(tasks.size() - LIST_LIMIT)
          .append(" more.</p>");
    }
    return sb.toString();
  }

  private static void appendTextTasks(StringBuilder sb, List<ListedTask> tasks, String emptyMessage) {
    if (tasks.isEmpty()) {
      sb.append("- ").append(emptyMessage).append("\n");
      return;
    }
    int shown = Math.min(LIST_LIMIT, tasks.size());
    for (int i = 0; i < shown; i++) {
      ListedTask t = tasks.get(i);
      sb.append("- ").append(t.projectName()).append(" — ").append(t.title())
          .append(" (").append(labelStatus(t.status()))
          .append(", due ").append(TaskDueDates.format(t.dueDate())).append(")\n");
    }
    if (tasks.size() > LIST_LIMIT) {
      sb.append("- and ").append(tasks.size() - LIST_LIMIT).append(" more.\n");
    }
  }

  private static String labelStatus(String status) {
    if (status == null) return "";
    return switch (status) {
      case "todo" -> "To do";
      case "in_progress" -> "In progress";
      case "in_review" -> "In review";
      case "done" -> "Done";
      case "active" -> "Active";
      case "archived" -> "Archived";
      case "completed" -> "Completed";
      default -> status.replace('_', ' ');
    };
  }

  private static int count(Snapshot snapshot, String status) {
    return countMap(snapshot.statusCounts(), status);
  }

  private static int countMap(Map<String, Integer> statusCounts, String status) {
    return statusCounts.getOrDefault(status, 0);
  }

  private static String blankToFallback(String value, String fallback) {
    return value == null || value.isBlank() ? fallback : value.trim();
  }

  private static String nullToEmpty(String value) {
    return value == null ? "" : value;
  }
}
