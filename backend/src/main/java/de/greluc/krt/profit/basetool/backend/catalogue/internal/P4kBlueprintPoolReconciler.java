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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintPoolDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintPoolSlot;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintRewardSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Imports the catalogue's blueprint pools (REQ-P4K-106): each pool is matched by its P4K GUID or
 * added, and its slots and reward sources replace the stored ones whenever the catalogue states
 * them. A slot keeps the GUID of its blueprint, so a blueprint the Basetool lacks does not drop the
 * slot.
 */
@Component
@RequiredArgsConstructor
public class P4kBlueprintPoolReconciler {

  /** The report column of the total weight. */
  static final String TOTAL_WEIGHT = "total_weight";

  /** The report column of the slots. */
  static final String SLOTS = "slots";

  /** The report column of the reward sources. */
  static final String REWARD_SOURCES = "reward_sources";

  private final BlueprintPoolRepository poolRepository;

  /**
   * Reconciles every blueprint pool.
   *
   * @param records the catalogue's blueprint pools
   * @param context the run
   */
  void reconcile(@NotNull List<P4kBlueprintPoolDto> records, @NotNull P4kImportContext context) {
    new P4kGuidRows<>(P4kKind.BLUEPRINT_POOL, poolRepository)
        .reconcile(
            records,
            BlueprintPool::new,
            (record, row, writer) -> {
              writer.mirror(
                  P4kReportColumns.CLASS_NAME,
                  row.getClassName(),
                  record.className(),
                  row::setClassName);
              writer.mirror(
                  TOTAL_WEIGHT,
                  row.getTotalWeight(),
                  record.totalWeight().value(),
                  row::setTotalWeight);
            },
            P4kBlueprintPoolReconciler::linkLists,
            context);
  }

  /**
   * Sets a pool's slots and reward sources and, in an APPLY, attests the origins of its columns.
   *
   * @param pending the pool of the run
   */
  private static void linkLists(
      @NotNull P4kGuidRows.Pending<P4kBlueprintPoolDto, BlueprintPool> pending) {
    BlueprintPool row = pending.row();
    P4kBlueprintPoolDto record = pending.record();
    List<P4kBlueprintPoolSlot> slots = record.slots();
    pending.links(
        SLOTS,
        row.getSlots(),
        slots == null ? null : slots.stream().map(P4kBlueprintPoolReconciler::slot).toList(),
        row::setSlots);
    pending.links(
        REWARD_SOURCES,
        row.getRewardSources(),
        record.rewardSources().stream().map(P4kBlueprintPoolReconciler::source).toList(),
        row::setRewardSources);
    if (pending.context().isApply()) {
      row.setP4kValueOrigins(
          row.getP4kValueOrigins()
              .confirm(
                  P4kReportColumns.CLASS_NAME,
                  row.getClassName(),
                  record.className(),
                  record.identityOrigin())
              .confirm(
                  TOTAL_WEIGHT,
                  row.getTotalWeight(),
                  record.totalWeight().value(),
                  record.totalWeight().origin()));
    }
  }

  /**
   * Turns a catalogue slot into its stored form.
   *
   * @param slot the catalogue's slot
   * @return the stored slot
   */
  @NotNull
  private static BlueprintPoolSlot slot(@NotNull P4kBlueprintPoolSlot slot) {
    return new BlueprintPoolSlot(
        P4kGuids.parse(slot.blueprintGuid().value()), slot.weight().value(), slot.origin());
  }

  /**
   * Turns a catalogue reward source into its stored form; its title is written in both languages as
   * the catalogue states it.
   *
   * @param source the catalogue's reward source
   * @return the stored reward source
   */
  @NotNull
  private static BlueprintPoolRewardSource source(@NotNull P4kBlueprintRewardSource source) {
    return new BlueprintPoolRewardSource(
        P4kGuids.parse(source.generatorGuid().value()),
        source.generatorRecordPath().value(),
        P4kGuids.parse(source.contractId().value()),
        P4kLocalisedText.enOf(source.title()),
        P4kFields.germanName(source.title()),
        source.chance().value(),
        source.origin());
  }
}
