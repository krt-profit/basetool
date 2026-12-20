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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractScenarioDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractScenarioDto.FactionTiers;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractScenarioDto.Progression;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractScenarioDto.Tier;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Imports the catalogue's contract scenarios (REQ-P4K-109): each is matched by its P4K GUID or
 * added, and its reward tiers, flattened with their faction and progression, replace the stored
 * ones whenever the catalogue states them.
 */
@Component
@RequiredArgsConstructor
public class P4kContractScenarioReconciler {

  /** The report column of the record path. */
  static final String RECORD_PATH = "record_path";

  /** The report column of the reward tiers. */
  static final String TIERS = "tiers";

  private final GameContractScenarioRepository scenarioRepository;

  /**
   * Reconciles every contract scenario.
   *
   * @param records the catalogue's contract scenarios
   * @param context the run
   */
  void reconcile(@NotNull List<P4kContractScenarioDto> records, @NotNull P4kImportContext context) {
    new P4kGuidRows<>(P4kKind.CONTRACT_SCENARIO, scenarioRepository)
        .reconcile(
            records,
            GameContractScenario::new,
            (record, row, writer) -> {
              writer.mirror(
                  P4kReportColumns.CLASS_NAME,
                  row.getClassName(),
                  record.className(),
                  row::setClassName);
              writer.mirror(
                  RECORD_PATH, row.getRecordPath(), record.recordPath(), row::setRecordPath);
            },
            P4kContractScenarioReconciler::linkTiers,
            context);
  }

  /**
   * Sets a scenario's tiers and, in an APPLY, attests the origins of its columns.
   *
   * @param pending the scenario of the run
   */
  private static void linkTiers(
      @NotNull P4kGuidRows.Pending<P4kContractScenarioDto, GameContractScenario> pending) {
    GameContractScenario row = pending.row();
    P4kContractScenarioDto record = pending.record();
    pending.links(TIERS, row.getTiers(), tiers(record.factionTiers()), row::setTiers);
    if (pending.context().isApply()) {
      row.setP4kValueOrigins(
          row.getP4kValueOrigins()
              .confirm(
                  P4kReportColumns.CLASS_NAME,
                  row.getClassName(),
                  record.className(),
                  record.identityOrigin())
              .confirm(
                  RECORD_PATH, row.getRecordPath(), record.recordPath(), record.identityOrigin()));
    }
  }

  /**
   * Flattens the faction reward tiers into one row per tier; a tier carries the strictest origin of
   * its own values and those of its faction and progression.
   *
   * @param factions the catalogue's faction reward tiers, or {@code null}
   * @return the stored tiers in the catalogue's order; {@code null} when the catalogue states no
   *     list
   */
  @Nullable
  private static List<GameContractScenarioTier> tiers(@Nullable List<FactionTiers> factions) {
    if (factions == null) {
      return null;
    }
    List<GameContractScenarioTier> rows = new ArrayList<>();
    for (int f = 0; f < factions.size(); f++) {
      FactionTiers faction = factions.get(f);
      for (int p = 0; p < faction.progressions().size(); p++) {
        Progression progression = faction.progressions().get(p);
        for (int t = 0; t < progression.tiers().size(); t++) {
          Tier tier = progression.tiers().get(t);
          rows.add(
              new GameContractScenarioTier(
                  f,
                  P4kGuids.parse(faction.factionGuid()),
                  P4kGuids.parse(faction.factionReputationGuid()),
                  faction.pointsAsPercent(),
                  p,
                  progression.completionType(),
                  progression.minMultiplierThreshold(),
                  t,
                  tier.minPoints(),
                  tier.globalPointsMultiplier(),
                  tier.badgeToAward(),
                  tier.blueprintPoolGuids().stream()
                      .map(P4kGuids::parse)
                      .filter(Objects::nonNull)
                      .toList(),
                  faction.origin().and(progression.origin()).and(tier.origin())));
        }
      }
    }
    return rows;
  }
}
