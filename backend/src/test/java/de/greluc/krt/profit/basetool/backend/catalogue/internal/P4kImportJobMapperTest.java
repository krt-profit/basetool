/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportFailure;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJob;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobStatus;
import de.greluc.krt.profit.basetool.testsupport.logging.LogLines;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pins that {@link P4kImportJobMapper} maps an unreadable stored result to no result and logs it by
 * class and property path, never with the stored content (REQ-OBS-004), and compares a finished
 * preview's Build with the newest applied run (REQ-P4K-107).
 */
class P4kImportJobMapperTest {

  private static final String MARKER = "SECRETMARKER06";

  private static final Instant APPLIED_AT = Instant.parse("2026-12-17T18:04:00Z");

  private final P4kImportRunRepository runRepository = mock(P4kImportRunRepository.class);

  private final P4kImportJobMapper mapper =
      new P4kImportJobMapper(
          new P4kImportResultCodec(JsonMapper.builder().build()),
          new P4kBuildOrder(runRepository, new P4kRejections(new SimpleMeterRegistry())),
          runRepository);

  /**
   * A finished preview whose result names a Build of the given change number.
   *
   * @param changeNumber the Build's change number as the catalogue writes it
   * @return the job
   */
  private static P4kImportJob finishedPreview(String changeNumber) {
    P4kImportJob job = new P4kImportJob();
    job.setKind(P4kImportJobKind.PREVIEW);
    job.setStatus(P4kImportJobStatus.SUCCEEDED);
    job.setResultJson(
        "{\"dryRun\": true, \"createItemsAndShips\": true, \"ingredientsResolved\": 0,"
            + " \"build\": {\"channel\": \"LIVE\", \"branch\": \"sc-alpha-4.10.0\","
            + " \"version\": \"4.10.0-LIVE."
            + changeNumber
            + "\", \"changeNumber\": \""
            + changeNumber
            + "\"}}");
    return job;
  }

  /**
   * Stubs the newest applied run.
   *
   * @param changeNumber its change number
   */
  private void newestRun(long changeNumber) {
    newestRun(changeNumber, UUID.randomUUID());
  }

  private void newestRun(long changeNumber, UUID id) {
    P4kImportRun run = new P4kImportRun();
    run.setId(id);
    run.setChangeNumber(changeNumber);
    run.setBuildVersion("4.10.0-LIVE." + changeNumber);
    run.setAppliedAt(APPLIED_AT);
    when(runRepository.findFirstByOrderByChangeNumberDescAppliedAtDesc())
        .thenReturn(Optional.of(run));
  }

  @Test
  void anUnreadableStoredResultMapsToNoResultAndIsLoggedWithoutItsContent() {
    P4kImportJob job = new P4kImportJob();
    job.setResultJson("{\"dryRun\": \"" + MARKER + "\"}");

    Logger logger = (Logger) LoggerFactory.getLogger(P4kImportResultCodec.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    P4kImportJobDto dto;
    try {
      dto = mapper.toDto(job);
    } finally {
      logger.detachAppender(appender);
    }

    assertThat(dto.result()).isNull();
    assertThat(appender.list)
        .singleElement()
        .satisfies(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.WARN);
          assertThat(event.getFormattedMessage())
              .startsWith("P4K import job: stored result_json could not be parsed (exception=")
              .endsWith(" path=dryRun)");
        });
    assertThat(LogLines.rendered(appender.list)).doesNotContain(MARKER);
  }

  @Test
  void aBlankStoredResultMapsToNoResultWithoutALogLine() {
    P4kImportJob job = new P4kImportJob();
    job.setResultJson("  ");

    assertThat(mapper.toDto(job).result()).isNull();
  }

  @Test
  void aFailedApply_tellsWhetherItsRunWasCommitted_andTheRunsAreReadOnce() {
    P4kImportJob committed = failedApply();
    P4kImportJob refused = failedApply();
    P4kImportJob running = failedApply();
    running.setStatus(P4kImportJobStatus.RUNNING);
    when(runRepository.findJobIdsAmong(List.of(committed.getId(), refused.getId())))
        .thenReturn(Set.of(committed.getId()));

    List<P4kImportJobDto> dtos = mapper.toDtos(List.of(committed, refused, running));

    assertThat(dtos).extracting(P4kImportJobDto::applied).containsExactly(true, false, false);
    assertThat(dtos.getFirst().failureReason()).isEqualTo(P4kImportFailure.INTERRUPTED);
    verify(runRepository).findJobIdsAmong(any());
  }

  private static P4kImportJob failedApply() {
    P4kImportJob job = new P4kImportJob();
    job.setId(UUID.randomUUID());
    job.setKind(P4kImportJobKind.APPLY);
    job.setStatus(P4kImportJobStatus.FAILED);
    job.setFailureReason(P4kImportFailure.INTERRUPTED);
    return job;
  }

  @Test
  void aPreviewOfTheNewestRunsBuild_isAlreadyApplied_andNamesThatRun() {
    newestRun(13_220_821L);

    P4kImportJobDto dto = mapper.toDto(finishedPreview("13220821"));

    assertThat(dto.buildCheck())
        .isEqualTo(
            new P4kImportJobDto.BuildCheck(
                P4kBuildStanding.ALREADY_APPLIED, 13_220_821L, "4.10.0-LIVE.13220821", APPLIED_AT));
  }

  @Test
  void aPreviewBelowTheNewestRun_isOlder_andOneAboveItIsNewer() {
    newestRun(13_220_821L);

    List<P4kImportJobDto> dtos =
        mapper.toDtos(List.of(finishedPreview("13220820"), finishedPreview("13400000")));

    assertThat(dtos)
        .extracting(dto -> dto.buildCheck().standing())
        .containsExactly(P4kBuildStanding.OLDER, P4kBuildStanding.NEWER);
    verify(runRepository).findFirstByOrderByChangeNumberDescAppliedAtDesc();
  }

  @Test
  void aPreviewBeforeTheFirstRun_isNewer_andNamesNoRun() {
    when(runRepository.findFirstByOrderByChangeNumberDescAppliedAtDesc())
        .thenReturn(Optional.empty());

    P4kImportJobDto dto = mapper.toDto(finishedPreview("13220821"));

    assertThat(dto.buildCheck())
        .isEqualTo(new P4kImportJobDto.BuildCheck(P4kBuildStanding.NEWER, null, null, null));
  }

  @Test
  void aPreview_isOutdated_onceTheNewestRunIsNotTheOneItWasComputedAgainst() {
    UUID first = UUID.randomUUID();
    P4kImportJob current = finishedPreview("13400000", first);
    P4kImportJob older = finishedPreview("13400000", UUID.randomUUID());
    P4kImportJob legacy = finishedPreview("13400000");
    P4kImportJob apply = finishedPreview("13400000", UUID.randomUUID());
    apply.setKind(P4kImportJobKind.APPLY);

    assertThat(mapper.toDto(legacy).outdated()).isFalse();
    newestRun(13_220_821L, first);

    assertThat(mapper.toDtos(List.of(current, older, legacy, apply)))
        .extracting(P4kImportJobDto::outdated)
        .containsExactly(false, true, true, false);
  }

  private static P4kImportJob finishedPreview(String changeNumber, UUID basedOnRunId) {
    P4kImportJob job = finishedPreview(changeNumber);
    job.setResultJson(
        job.getResultJson()
            .replace("{\"dryRun\"", "{\"basedOnRunId\": \"" + basedOnRunId + "\", \"dryRun\""));
    return job;
  }

  @Test
  void anApplyJobAndARunningPreview_getNoCheck_andReadNoRun() {
    P4kImportJob apply = finishedPreview("13220821");
    apply.setKind(P4kImportJobKind.APPLY);
    P4kImportJob running = finishedPreview("13220821");
    running.setStatus(P4kImportJobStatus.RUNNING);

    assertThat(mapper.toDtos(List.of(apply, running)))
        .allSatisfy(dto -> assertThat(dto.buildCheck()).isNull());
    verify(runRepository, never()).findFirstByOrderByChangeNumberDescAppliedAtDesc();
  }
}
