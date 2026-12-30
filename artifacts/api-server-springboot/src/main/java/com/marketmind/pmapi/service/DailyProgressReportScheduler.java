package com.marketmind.pmapi.service;

import com.marketmind.pmapi.config.PmToolProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@Service
public class DailyProgressReportScheduler {
  private static final Logger log = LoggerFactory.getLogger(DailyProgressReportScheduler.class);

  private final JdbcTemplate jdbcTemplate;
  private final TeamUpdateEmailService teamUpdateEmailService;
  private final PmToolProperties pmToolProperties;

  @Value("${pm.daily-progress-report.enabled:true}")
  private boolean enabled;

  @Value("${pm.daily-progress-report.zone:UTC}")
  private String zone;

  public DailyProgressReportScheduler(
      JdbcTemplate jdbcTemplate,
      TeamUpdateEmailService teamUpdateEmailService,
      PmToolProperties pmToolProperties
  ) {
    this.jdbcTemplate = jdbcTemplate;
    this.teamUpdateEmailService = teamUpdateEmailService;
    this.pmToolProperties = pmToolProperties;
  }

  /**
   * Weekdays at 08:00 by default.
   * Override via:
   * - pm.daily-progress-report.cron
   * - pm.daily-progress-report.zone
   */
  @Scheduled(
      cron = "${pm.daily-progress-report.cron:0 0 8 * * 1-5}",
      zone = "${pm.daily-progress-report.zone:UTC}"
  )
  public void sendDailyProgressReport() {
    if (!enabled) {
      log.debug("Daily progress report skipped (disabled)");
      return;
    }

    LocalDate today = LocalDate.now(resolveZone());
    List<DailyProgressReport.ProjectRow> projects = jdbcTemplate.query(
        "select id, name, status from projects order by id asc",
        (rs, rowNum) -> new DailyProgressReport.ProjectRow(
            rs.getInt("id"),
            rs.getString("name"),
            rs.getString("status")
        )
    );
    List<DailyProgressReport.TaskRow> tasks = jdbcTemplate.query(
        "select id, title, project_id, status, due_date, priority from tasks order by id asc",
        (rs, rowNum) -> new DailyProgressReport.TaskRow(
            rs.getInt("id"),
            rs.getString("title"),
            rs.getInt("project_id"),
            rs.getString("status"),
            rs.getString("due_date"),
            rs.getString("priority")
        )
    );

    DailyProgressReport.Snapshot snapshot = DailyProgressReport.build(projects, tasks, today);
    String dashboardUrl = pmToolProperties.getBaseUrl() + "/dashboard";
    String projectUrlPrefix = pmToolProperties.getBaseUrl() + "/projects/";
    String logoImgTag = teamUpdateEmailService.logoImgTag();
    String html = DailyProgressReport.html(snapshot, logoImgTag, dashboardUrl, projectUrlPrefix);
    String text = DailyProgressReport.text(snapshot, dashboardUrl);

    teamUpdateEmailService.sendHtmlToAllUsers(DailyProgressReport.subject(snapshot), html, text);
    log.info(
        "Daily progress report sent: date={} progressPct={} openTasks={} overdue={}",
        snapshot.reportDate(),
        snapshot.progressPct(),
        snapshot.openTasks(),
        snapshot.overdueTasks().size()
    );
  }

  private ZoneId resolveZone() {
    try {
      return ZoneId.of(zone == null || zone.isBlank() ? "UTC" : zone.trim());
    } catch (Exception ex) {
      log.warn("Invalid pm.daily-progress-report.zone '{}', falling back to UTC", zone);
      return ZoneId.of("UTC");
    }
  }
}
