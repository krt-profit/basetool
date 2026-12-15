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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * The state row stores the applied set, how the last read went, when a read last succeeded and
 * since when the applied set is not the build's (REQ-P4K-097).
 */
class ScmdbStateTest {

  private static final Instant FIRST = Instant.parse("2026-12-01T10:00:00Z");
  private static final Instant SECOND = Instant.parse("2026-12-02T10:00:00Z");
  private static final Instant THIRD = Instant.parse("2026-12-03T10:00:00Z");

  @Test
  void applyingASet_storesItsBuildTextReadTimeAndCounts() {
    ScmdbState state = new ScmdbState();

    state.apply(ScmdbTestSets.set(ScmdbTestSets.LIVE_TEXT, ScmdbTestSets.ISSUES_JSON), FIRST);

    assertThat(state.getSetVersion()).isEqualTo(ScmdbTestSets.LIVE_TEXT);
    assertThat(state.getSetChangeNumber()).isEqualTo(ScmdbTestSets.LIVE_CHANGE);
    assertThat(state.getSetReadAt()).isEqualTo(FIRST);
    assertThat(state.getSetJson()).isEqualTo(ScmdbTestSets.ISSUES_JSON);
    assertThat(state.getBlueprintRecords()).isEqualTo(2);
    assertThat(state.getBlueprintPools()).isEqualTo(1);
    assertThat(state.getEntities()).isEqualTo(3);
    assertThat(state.getContracts()).isEqualTo(1);
    assertThat(state.getChannel()).isEqualTo(ScmdbState.LIVE);
  }

  @Test
  void eachSection_isCountedFromItsOwnColumn() {
    ScmdbState state = new ScmdbState();
    state.apply(ScmdbTestSets.set(ScmdbTestSets.LIVE_TEXT, ScmdbTestSets.ISSUES_JSON), FIRST);

    assertThat(state.count(ScmdbSection.BLUEPRINT_RECORD)).isEqualTo(2);
    assertThat(state.count(ScmdbSection.BLUEPRINT_POOL)).isEqualTo(1);
    assertThat(state.count(ScmdbSection.ENTITY)).isEqualTo(3);
    assertThat(state.count(ScmdbSection.CONTRACT)).isEqualTo(1);
    assertThat(new ScmdbState().count(ScmdbSection.ENTITY)).isZero();
  }

  @Test
  void aReadThatReachedScmdb_recordsItsOutcomeAndSuccess() {
    ScmdbState state = new ScmdbState();

    state.attempted(ScmdbTestSets.LIVE_CHANGE, ScmdbOutcome.NO_FILE_FOR_BUILD, FIRST);

    assertThat(state.getBuildChangeNumber()).isEqualTo(ScmdbTestSets.LIVE_CHANGE);
    assertThat(state.getLastAttemptAt()).isEqualTo(FIRST);
    assertThat(state.getLastOutcome()).isEqualTo(ScmdbOutcome.NO_FILE_FOR_BUILD);
    assertThat(state.getLastSuccessAt()).isEqualTo(FIRST);
  }

  @Test
  void aFailedRead_keepsTheLastSuccess() {
    ScmdbState state = new ScmdbState();
    state.attempted(ScmdbTestSets.LIVE_CHANGE, ScmdbOutcome.READ, FIRST);

    state.attempted(ScmdbTestSets.LIVE_CHANGE, ScmdbOutcome.FAILED, SECOND);

    assertThat(state.getLastAttemptAt()).isEqualTo(SECOND);
    assertThat(state.getLastOutcome()).isEqualTo(ScmdbOutcome.FAILED);
    assertThat(state.getLastSuccessAt()).isEqualTo(FIRST);
  }

  @Test
  void aFailedFirstRead_recordsNoSuccess() {
    ScmdbState state = new ScmdbState();

    state.attempted(ScmdbTestSets.LIVE_CHANGE, ScmdbOutcome.FAILED, FIRST);

    assertThat(state.getLastSuccessAt()).isNull();
  }

  @Test
  void anAppliedSetOfTheBuild_isNoMismatch() {
    ScmdbState state = new ScmdbState();
    state.apply(ScmdbTestSets.set(ScmdbTestSets.LIVE_TEXT, ScmdbTestSets.ISSUES_JSON), FIRST);

    state.attempted(ScmdbTestSets.LIVE_CHANGE, ScmdbOutcome.READ, FIRST);

    assertThat(state.getMismatchSince()).isNull();
  }

  @Test
  void aMismatch_startsAtTheFirstRead_andKeepsThatTimeWhileItLasts() {
    ScmdbState state = new ScmdbState();
    state.apply(ScmdbTestSets.set(ScmdbTestSets.LIVE_TEXT, ScmdbTestSets.ISSUES_JSON), FIRST);

    state.attempted(ScmdbTestSets.NEXT_LIVE_CHANGE, ScmdbOutcome.NO_FILE_FOR_BUILD, SECOND);
    state.attempted(ScmdbTestSets.NEXT_LIVE_CHANGE, ScmdbOutcome.FAILED, THIRD);

    assertThat(state.getMismatchSince()).isEqualTo(SECOND);
  }

  @Test
  void noAppliedSet_isAMismatch() {
    ScmdbState state = new ScmdbState();

    state.attempted(ScmdbTestSets.LIVE_CHANGE, ScmdbOutcome.NO_FILE_FOR_BUILD, FIRST);

    assertThat(state.getMismatchSince()).isEqualTo(FIRST);
  }

  @Test
  void theSetOfTheBuild_endsTheMismatch() {
    ScmdbState state = new ScmdbState();
    state.apply(ScmdbTestSets.set(ScmdbTestSets.LIVE_TEXT, ScmdbTestSets.ISSUES_JSON), FIRST);
    state.attempted(ScmdbTestSets.NEXT_LIVE_CHANGE, ScmdbOutcome.NO_FILE_FOR_BUILD, FIRST);

    state.apply(ScmdbTestSets.set(ScmdbTestSets.NEXT_LIVE_TEXT, ScmdbTestSets.ISSUES_JSON), SECOND);
    state.attempted(ScmdbTestSets.NEXT_LIVE_CHANGE, ScmdbOutcome.READ, SECOND);

    assertThat(state.getMismatchSince()).isNull();
    assertThat(state.getSetVersion()).isEqualTo(ScmdbTestSets.NEXT_LIVE_TEXT);
    assertThat(state.getSetChangeNumber()).isEqualTo(ScmdbTestSets.NEXT_LIVE_CHANGE);
  }
}
