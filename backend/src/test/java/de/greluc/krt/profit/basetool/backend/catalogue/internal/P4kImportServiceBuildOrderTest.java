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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDomain;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventDto;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kChangeNumber;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

/**
 * An APPLY never rolls the catalogue back to an older Build (REQ-P4K-004), and applies the newest
 * applied run's Build again only on the admin's override, audited (REQ-P4K-107).
 */
@SpringBootTest
@Transactional
class P4kImportServiceBuildOrderTest {

  /** The admin's choices with the re-apply override ticked. */
  private static final P4kApplyChoices REAPPLY = new P4kApplyChoices(false, false, true);

  /** The admin's choices with every box but the re-apply override ticked. */
  private static final P4kApplyChoices NO_REAPPLY = new P4kApplyChoices(true, true, false);

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportRunRepository runRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private MeterRegistry meterRegistry;
  @Autowired private AuditService auditService;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  private double olderBuildRefusals() {
    return refusals("older_build");
  }

  private double refusals(String reason) {
    Counter counter =
        meterRegistry
            .find(CatalogueMetricNames.P4K_IMPORT_REJECTED)
            .tag("reason", reason)
            .counter();
    return counter == null ? 0 : counter.count();
  }

  @Test
  void anOlderBuild_isRefusedAndWritesNothing() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    GameItem shield = new GameItem();
    shield.setName("Build order shield");
    shield.setClassName(P4kTestCatalogues.SHIELD_CLASS);
    gameItemRepository.save(shield);
    long runsBefore = runRepository.count();
    double refusalsBefore = olderBuildRefusals();

    assertThatThrownBy(() -> runs.apply(P4kTestCatalogues.withChangeNumber("12900000"), false))
        .isInstanceOf(BadRequestException.class);

    assertThat(runRepository.count()).isEqualTo(runsBefore);
    assertThat(shield.getP4kUuid()).isNull();
    assertThat(olderBuildRefusals()).isEqualTo(refusalsBefore + 1);
  }

  @Test
  void aPreviewOfAnOlderBuild_isRefusedLikeItsApply() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    double refusalsBefore = olderBuildRefusals();

    assertThatThrownBy(() -> runs.previewWithReport(P4kTestCatalogues.withChangeNumber("12900000")))
        .isInstanceOf(BadRequestException.class)
        .hasMessageContaining("older than the last applied one");

    assertThat(olderBuildRefusals()).isEqualTo(refusalsBefore + 1);
  }

  @Test
  void theSameBuild_appliesAgainOnTheOverride_andChangesNoValueASecondTime() {
    GameItem shield = new GameItem();
    shield.setName("Same build shield");
    shield.setClassName(P4kTestCatalogues.SHIELD_CLASS);
    gameItemRepository.save(shield);
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    String description = shield.getDescriptionEn();
    String nameKey = shield.getNameKey();

    P4kImportResultDto again = runs.apply(P4kTestCatalogues.fixtureBytes(), REAPPLY);

    assertThat(again.items().enriched()).isZero();
    assertThat(shield.getDescriptionEn()).isEqualTo(description);
    assertThat(shield.getNameKey()).isEqualTo(nameKey);
  }

  @Test
  void theSameBuild_withoutTheOverride_isRefusedAndWritesNothing() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    long runsBefore = runRepository.count();
    double refusalsBefore = refusals("same_build");

    assertThatThrownBy(() -> runs.apply(P4kTestCatalogues.fixtureBytes(), NO_REAPPLY))
        .isInstanceOf(BadRequestException.class)
        .hasMessageContaining("is the one the last applied run carries");

    assertThat(runRepository.count()).isEqualTo(runsBefore);
    assertThat(refusals("same_build")).isEqualTo(refusalsBefore + 1);
  }

  @Test
  void aPreviewOfTheSameBuild_isNotRefused() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    double refusalsBefore = refusals("same_build");

    assertThat(runs.preview(P4kTestCatalogues.fixtureBytes()).dryRun()).isTrue();

    assertThat(refusals("same_build")).isEqualTo(refusalsBefore);
  }

  @Test
  void aReapply_isAudited_andANewerBuildWithTheOverrideIsNot() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    P4kImportResultDto again = runs.apply(P4kTestCatalogues.fixtureBytes(), REAPPLY);
    P4kImportResultDto newer = runs.apply(P4kTestCatalogues.withChangeNumber("13300000"), REAPPLY);

    assertThat(reapplyEvents(again.runId()))
        .singleElement()
        .satisfies(event -> {
          assertThat(event.subjectId()).isEqualTo(again.runId());
          assertThat(event.details()).contains("change=" + P4kTestCatalogues.CHANGE_NUMBER);
        });
    assertThat(reapplyEvents(newer.runId())).isEmpty();
  }

  @Test
  void theStanding_followsTheHighestAppliedChangeNumber() {
    assertThat(P4kBuildStanding.of(12_913_470L, null)).isEqualTo(P4kBuildStanding.NEWER);
    assertThat(P4kBuildStanding.of(12_913_471L, 12_913_470L)).isEqualTo(P4kBuildStanding.NEWER);
    assertThat(P4kBuildStanding.of(12_913_470L, 12_913_470L))
        .isEqualTo(P4kBuildStanding.ALREADY_APPLIED);
    assertThat(P4kBuildStanding.of(12_913_469L, 12_913_470L)).isEqualTo(P4kBuildStanding.OLDER);
  }

  @Test
  void changeNumbers_compareAsNumbers_notAsText() {
    assertThat(P4kChangeNumber.parse("9")).isLessThan(P4kChangeNumber.parse("10"));
    runs.apply(P4kTestCatalogues.withChangeNumber("10"), false);

    assertThatThrownBy(() -> runs.apply(P4kTestCatalogues.withChangeNumber("9"), false))
        .isInstanceOf(BadRequestException.class);
  }

  private List<AuditEventDto> reapplyEvents(UUID runId) {
    return auditService
        .getEvents(
            AuditDomain.CATALOGUE,
            null,
            null,
            null,
            CatalogueAuditEventType.CATALOGUE_P4K_BUILD_REAPPLIED,
            null,
            PageRequest.of(0, 50))
        .getContent()
        .stream()
        .filter(event -> runId.equals(event.subjectId()))
        .toList();
  }
}
