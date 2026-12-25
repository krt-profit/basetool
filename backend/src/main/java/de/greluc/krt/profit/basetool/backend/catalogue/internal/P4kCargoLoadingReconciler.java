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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoBoxValue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCargoLoadingRuleDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Imports the game's global records of the cargo loading times and fees (REQ-P4K-120): each is
 * matched by its P4K GUID or added, and its columns mirror the record.
 */
@Component
@RequiredArgsConstructor
public class P4kCargoLoadingReconciler {

  /** The mirrored columns. */
  private static final P4kMirroredFacts<P4kCargoLoadingRuleDto, CargoLoadingRule> FACTS =
      new P4kMirroredFacts<>(
          List.of(
              new P4kMirroredFacts.Fact<>(
                  "base_loading_seconds",
                  CargoLoadingRule::getBaseLoadingSeconds,
                  CargoLoadingRule::setBaseLoadingSeconds,
                  P4kCargoLoadingRuleDto::baseLoadingSeconds),
              new P4kMirroredFacts.Fact<>(
                  "base_unloading_seconds",
                  CargoLoadingRule::getBaseUnloadingSeconds,
                  CargoLoadingRule::setBaseUnloadingSeconds,
                  P4kCargoLoadingRuleDto::baseUnloadingSeconds),
              new P4kMirroredFacts.Fact<>(
                  "deck_seconds_per_scu",
                  CargoLoadingRule::getDeckSecondsPerScu,
                  CargoLoadingRule::setDeckSecondsPerScu,
                  P4kCargoLoadingRuleDto::deckSecondsPerScu),
              new P4kMirroredFacts.Fact<>(
                  "box_loading_seconds",
                  CargoLoadingRule::getBoxLoadingSeconds,
                  CargoLoadingRule::setBoxLoadingSeconds,
                  P4kCargoLoadingRuleDto::boxLoadingSeconds,
                  P4kCargoLoadingReconciler::label),
              new P4kMirroredFacts.Fact<>(
                  "box_unloading_seconds",
                  CargoLoadingRule::getBoxUnloadingSeconds,
                  CargoLoadingRule::setBoxUnloadingSeconds,
                  P4kCargoLoadingRuleDto::boxUnloadingSeconds,
                  P4kCargoLoadingReconciler::label),
              new P4kMirroredFacts.Fact<>(
                  "base_fee",
                  CargoLoadingRule::getBaseFee,
                  CargoLoadingRule::setBaseFee,
                  P4kCargoLoadingRuleDto::baseFee),
              new P4kMirroredFacts.Fact<>(
                  "box_fees",
                  CargoLoadingRule::getBoxFees,
                  CargoLoadingRule::setBoxFees,
                  P4kCargoLoadingRuleDto::boxFees,
                  P4kCargoLoadingReconciler::label)));

  private final CargoLoadingRuleRepository repository;

  /**
   * Reconciles every global cargo record.
   *
   * @param records the catalogue's records
   * @param context the run
   */
  void reconcile(@NotNull List<P4kCargoLoadingRuleDto> records, @NotNull P4kImportContext context) {
    new P4kGuidRows<>(P4kKind.CARGO_LOADING_RULE, repository)
        .reconcile(
            records,
            CargoLoadingRule::new,
            (record, row, writer) -> {
              writer.mirror(
                  P4kReportColumns.CLASS_NAME,
                  row.getClassName(),
                  record.className(),
                  row::setClassName);
              FACTS.mirror(record, row, writer);
            },
            P4kCargoLoadingReconciler::attest,
            context);
  }

  /**
   * Attests the origins of a row's columns in an APPLY.
   *
   * @param pending the record of the run
   */
  private static void attest(
      @NotNull P4kGuidRows.Pending<P4kCargoLoadingRuleDto, CargoLoadingRule> pending) {
    if (pending.context().isApply()) {
      CargoLoadingRule row = pending.row();
      P4kCargoLoadingRuleDto record = pending.record();
      row.setP4kValueOrigins(
          FACTS
              .attest(row.getP4kValueOrigins(), record, row)
              .confirm(
                  P4kReportColumns.CLASS_NAME,
                  row.getClassName(),
                  record.className(),
                  record.identityOrigin()));
    }
  }

  /**
   * Renders the values per box size for the change report.
   *
   * @param values the values
   * @return each size with its value, e.g. {@code 1.0=2.0, 2.0=3.0}
   */
  @NotNull
  private static String label(@NotNull List<CargoBoxValue> values) {
    return values.stream()
        .map(box -> box.boxScu() + "=" + box.value())
        .collect(Collectors.joining(", "));
  }
}
