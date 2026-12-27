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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKindCompleteness;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

/** When a run removes the rows of an item table the catalogue no longer supports (REQ-P4K-012). */
class P4kTableSweepTest {

  private static final String TABLE = "itemStats";
  private static final String FIELD = "items";

  @Test
  void aCompleteCatalogue_removesUpToTheGuardsShare() {
    P4kImportContext context = context(false);

    assertThat(sweep(P4kKindCompleteness.COMPLETE, context).removes(TABLE, FIELD, rows(5)))
        .isTrue();

    assertThat(context.getReport().tableSweeps())
        .singleElement()
        .satisfies(sweep -> {
          assertThat(sweep.dataset()).isEqualTo(TABLE);
          assertThat(sweep.outcome()).isEqualTo(P4kSweepOutcome.SWEPT);
          assertThat(sweep.known()).isEqualTo(100);
          assertThat(sweep.toStamp()).isEqualTo(5);
        });
    assertThat(context.getReport().changes()).isEmpty();
  }

  @Test
  void moreThanTheGuardsShare_needsTheOverride() {
    P4kImportContext guarded = context(false);
    P4kImportContext overridden = context(true);

    assertThat(sweep(P4kKindCompleteness.COMPLETE, guarded).removes(TABLE, FIELD, rows(6)))
        .isFalse();
    assertThat(sweep(P4kKindCompleteness.COMPLETE, overridden).removes(TABLE, FIELD, rows(6)))
        .isTrue();

    assertOutcome(guarded, P4kSweepOutcome.SKIPPED_MASS_GUARD);
    assertOutcome(overridden, P4kSweepOutcome.SWEPT);
  }

  @Test
  void aCatalogueThatDoesNotStateTheTableCompletely_removesNothing_whateverTheOverride() {
    P4kImportContext context = context(true);

    assertThat(sweep(P4kKindCompleteness.PARTIAL, context).removes(TABLE, FIELD, rows(1)))
        .isFalse();

    assertOutcome(context, P4kSweepOutcome.SKIPPED_PARTIAL);
  }

  @Test
  void rowsOfUnlistedItems_stayUnlessTheItemsAreCompleteAndNotEmpty() {
    P4kImportContext context = context(false);

    assertThat(sweep(P4kKindCompleteness.COMPLETE, context).keepsUnlisted(FIELD, true)).isNull();
    assertThat(sweep(P4kKindCompleteness.COMPLETE, context).keepsUnlisted(FIELD, false))
        .isEqualTo(P4kSweepOutcome.SKIPPED_EMPTY);
    assertThat(sweep(P4kKindCompleteness.EMPTY, context).keepsUnlisted(FIELD, true))
        .isEqualTo(P4kSweepOutcome.SKIPPED_EMPTY);
    assertThat(sweep(P4kKindCompleteness.PARTIAL, context).keepsUnlisted(FIELD, true))
        .isEqualTo(P4kSweepOutcome.SKIPPED_PARTIAL);
  }

  @Test
  void keptRowsOfUnlistedItems_areReportedAsSkipped_besideWhatTheRunRemoves() {
    P4kImportContext nothing = context(false);
    P4kImportContext some = context(false);
    P4kImportContext held = context(false);

    assertThat(removesListed(nothing, P4kSweepOutcome.SKIPPED_PARTIAL, 0)).isTrue();
    assertThat(removesListed(some, P4kSweepOutcome.SKIPPED_EMPTY, 5)).isTrue();
    assertThat(removesListed(held, P4kSweepOutcome.SKIPPED_PARTIAL, 6)).isFalse();

    assertThat(outcomes(nothing)).containsExactly(P4kSweepOutcome.SKIPPED_PARTIAL);
    assertThat(outcomes(some))
        .containsExactly(P4kSweepOutcome.SWEPT, P4kSweepOutcome.SKIPPED_EMPTY);
    assertThat(outcomes(held)).containsExactly(P4kSweepOutcome.SKIPPED_MASS_GUARD);
  }

  private static boolean removesListed(
      @NotNull P4kImportContext context, @NotNull P4kSweepOutcome unlistedKept, int toRemove) {
    return sweep(P4kKindCompleteness.COMPLETE, context)
        .removesListed(TABLE, unlistedKept, rows(toRemove));
  }

  @NotNull
  private static P4kTableSweep.Rows rows(int gone) {
    return new P4kTableSweep.Rows(100, gone, 0);
  }

  @NotNull
  private static List<P4kSweepOutcome> outcomes(@NotNull P4kImportContext context) {
    return context.getReport().tableSweeps().stream()
        .map(P4kImportResultDto.Sweep::outcome)
        .toList();
  }

  private static void assertOutcome(
      @NotNull P4kImportContext context, @NotNull P4kSweepOutcome outcome) {
    assertThat(context.getReport().tableSweeps())
        .singleElement()
        .satisfies(sweep -> assertThat(sweep.outcome()).isEqualTo(outcome));
  }

  @NotNull
  private static P4kTableSweep sweep(
      @NotNull String completeness, @NotNull P4kImportContext context) {
    return new P4kTableSweep(
        P4kKind.ITEM,
        new P4kCatalogueHead(
            null, null, Map.of(FIELD, new P4kKindCompleteness(completeness, null)), true),
        context);
  }

  @NotNull
  private static P4kImportContext context(boolean override) {
    P4kImportContext context =
        P4kImportContext.forApply(
            P4kTestCatalogues.reader()
                .read(new ByteArrayInputStream(P4kTestCatalogues.fixtureBytes()), Long.MAX_VALUE),
            Instant.EPOCH,
            UUID.randomUUID(),
            new P4kApplyChoices(false, override, false),
            Set.of());
    context.setMassGuard(
        new P4kMassGuard(
            Map.of(),
            Map.of(),
            override ? Map.of(new P4kMassGuard.Guarded(P4kKind.ITEM, TABLE), 100) : Map.of()));
    return context;
  }
}
