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
import static org.junit.jupiter.api.Named.named;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** A run's change report tells whether the run wrote a row of a kind (REQ-P4K-014). */
class P4kImportReportTest {

  private static final UUID GUID = UUID.fromString("339bd641-8dfb-4bc1-b273-5ffc5f702fbb");

  private static final P4kRecord RECORD = new GuidOnly(GUID.toString());

  private final P4kImportReport report = new P4kImportReport(Set.of());

  @Test
  void aRunThatOnlyFoundRecordsWroteNoRowOfTheKind() {
    report.matched(P4kKind.ITEM, false);
    report.unmatched(P4kKind.ITEM, RECORD);
    report.covered(P4kKind.ITEM, RECORD);
    report.identityMismatch(P4kKind.ITEM, RECORD, "wiki_uuid", UUID.randomUUID());
    report.unknownValue(P4kKind.ITEM, RECORD, "playability", "unheard-of");
    report.review(P4kKind.ITEM, RECORD, GUID, P4kReviewReason.SEEDED_NOT_CREATABLE, null);
    report.sweep(P4kKind.ITEM, P4kSweepOutcome.SKIPPED_PARTIAL, P4kMassGuard.Base.of(20), 1);

    assertThat(report.wroteRowsOf(P4kKind.ITEM)).isFalse();
  }

  @ParameterizedTest
  @MethodSource("writes")
  void aRowTheRunCreatedChangedStampedOrBroughtBackIsAWriteOfItsKind(
      @NotNull Consumer<P4kImportReport> write) {
    write.accept(report);

    assertThat(report.wroteRowsOf(P4kKind.ITEM)).isTrue();
    assertThat(report.wroteRowsOf(P4kKind.SHIP)).as("another kind").isFalse();
  }

  private static Stream<Named<Consumer<P4kImportReport>>> writes() {
    return Stream.of(
        named("added", report -> report.added(P4kKind.ITEM, RECORD)),
        named("changed", report -> report.changed(P4kKind.ITEM, RECORD, "name", "Old", "New")),
        named(
            "hidden",
            report -> report.changed(P4kKind.ITEM, RECORD, "p4k_hidden_at", null, "2026-12-01")),
        named(
            "vanished",
            report ->
                report.vanished(
                    P4kKind.ITEM,
                    new P4kKnownRow(UUID.randomUUID(), GUID, null, "Gone", false, false))),
        named("reappeared", report -> report.reappeared(P4kKind.ITEM, RECORD)),
        named("merged", report -> report.merged(P4kKind.ITEM, RECORD, "Twin", "Survivor")));
  }

  /**
   * A catalogue record with a GUID only.
   *
   * @param guid the GUID text
   */
  private record GuidOnly(@Nullable String guid) implements P4kRecord {

    @Override
    public @Nullable String className() {
      return null;
    }

    @Override
    public @Nullable String recordPath() {
      return null;
    }

    @Override
    public @Nullable P4kLocalisedText name() {
      return null;
    }
  }
}
