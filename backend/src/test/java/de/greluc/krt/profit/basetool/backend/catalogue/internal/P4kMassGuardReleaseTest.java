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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kMassGuard.Guarded;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** What the mass-guard box releases for a preview, and up to which removal (REQ-P4K-012). */
class P4kMassGuardReleaseTest {

  /** A table of item values. */
  private static final String TABLE = "defaultMounts";

  /** The rows the preview showed for its held kind. */
  private static final int SHOWN = 60;

  private static final Guarded ITEMS = new Guarded(P4kKind.ITEM, null);
  private static final Guarded MOUNTS = new Guarded(P4kKind.ITEM, TABLE);

  private final UUID run = UUID.randomUUID();

  @Test
  void theSameBase_releasesExactlyWhatThePreviewNamed_eachUpToWhatItShowed() {
    P4kMassGuardRelease release = P4kMassGuardRelease.ofBox(preview(run), run);

    assertThat(release.released()).isEqualTo(Map.of(ITEMS, SHOWN, MOUNTS, 0));
    assertThat(release.ignored()).isNull();
    assertThat(release.basedOnRunId()).isEqualTo(run);
  }

  @Test
  void anotherBase_releasesNothing() {
    for (UUID newest : new UUID[] {UUID.randomUUID(), null}) {
      P4kMassGuardRelease release = P4kMassGuardRelease.ofBox(preview(run), newest);

      assertThat(release.released()).isEmpty();
      assertThat(release.ignored()).isEqualTo(P4kMassGuardIgnored.PREVIEW_OUTDATED);
    }
    assertThat(P4kMassGuardRelease.ofBox(preview(null), run).released()).isEmpty();
  }

  @Test
  void anUnreadablePreview_releasesNothing() {
    P4kMassGuardRelease release = P4kMassGuardRelease.ofBox(null, run);

    assertThat(release.released()).isEmpty();
    assertThat(release.ignored()).isEqualTo(P4kMassGuardIgnored.PREVIEW_UNREADABLE);
  }

  @Test
  void beforeTheFirstRun_thePreviewCounts() {
    P4kMassGuardRelease release = P4kMassGuardRelease.ofBox(preview(null), null);

    assertThat(release.released()).containsOnlyKeys(ITEMS, MOUNTS);
    assertThat(release.ignored()).isNull();
  }

  @Test
  void aRemovalUpToTheShownNumber_isReleased_andALargerOneSaysWhyItIsNot() {
    P4kMassGuardRelease release = P4kMassGuardRelease.ofBox(preview(run), run);
    P4kMassGuard guard = new P4kMassGuard(Map.of(), Map.of(), release.released());

    assertThat(guard.releases(P4kKind.ITEM, null, SHOWN)).isTrue();
    assertThat(guard.releases(P4kKind.SHIP, null, 1)).isFalse();
    assertThat(release.ignoredAfter(guard)).isNull();

    assertThat(guard.releases(P4kKind.ITEM, null, SHOWN + 1)).isFalse();
    assertThat(release.ignoredAfter(guard)).isEqualTo(P4kMassGuardIgnored.REMOVAL_GREW);
  }

  @Test
  void aHoldThePreviewOnlyListed_releasesNoRemoval() {
    P4kMassGuardRelease release = P4kMassGuardRelease.ofBox(preview(run), run);
    P4kMassGuard guard = new P4kMassGuard(Map.of(), Map.of(), release.released());

    assertThat(guard.releases(P4kKind.ITEM, TABLE, 1)).isFalse();
    assertThat(guard.isOutgrown()).isTrue();
  }

  /**
   * Builds a preview that holds the items back, sweeps the ships and lists a table's hold.
   *
   * @param basedOn the newest applied run it was computed against
   * @return the preview's result
   */
  @NotNull
  private static P4kImportResultDto preview(@Nullable UUID basedOn) {
    Map<String, Object> fields =
        new HashMap<>(
            Map.of(
                "sweeps",
                List.of(
                    sweep(P4kKind.ITEM, P4kSweepOutcome.SKIPPED_MASS_GUARD, SHOWN),
                    sweep(P4kKind.SHIP, P4kSweepOutcome.SWEPT, 1)),
                "standingHolds",
                List.of(new P4kImportResultDto.Hold(P4kKind.ITEM, TABLE, 1000))));
    fields.put("basedOnRunId", basedOn);
    return JsonMapper.builder()
        .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .build()
        .convertValue(fields, P4kImportResultDto.class);
  }

  private static P4kImportResultDto.@NotNull Sweep sweep(
      @NotNull P4kKind kind, @NotNull P4kSweepOutcome outcome, int toStamp) {
    return new P4kImportResultDto.Sweep(kind, null, outcome, 1000, toStamp, 0, 0, null);
  }
}
