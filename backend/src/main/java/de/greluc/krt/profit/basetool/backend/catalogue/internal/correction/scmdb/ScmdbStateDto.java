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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionDto;
import java.time.Instant;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The scmdb panel of the P4K import page (REQ-P4K-097, REQ-P4K-099): the applied set, how the last
 * read went, since when the set is not the build's, the live scmdb corrections and the disabled
 * addresses.
 *
 * @param setVersion the applied set's build as scmdb names it, {@code null} before the first set
 * @param setReadAt when the applied set was read
 * @param blueprintRecords the applied set's blueprint entries
 * @param blueprintPools the applied set's pool entries, stored and counted only
 * @param entities the applied set's entity entries
 * @param contracts the applied set's contract entries, stored and counted only
 * @param buildChangeNumber the P4 change number the last read looked for
 * @param lastAttemptAt when the last read ran
 * @param lastOutcome how the last read ended
 * @param lastSuccessAt when a read last reached scmdb and decoded what it found
 * @param mismatchSince since when the applied set is not the build's, {@code null} while it is
 * @param corrections the live scmdb corrections, oldest first
 * @param disables the disabled addresses, oldest first
 */
public record ScmdbStateDto(
    @Nullable String setVersion,
    @Nullable Instant setReadAt,
    int blueprintRecords,
    int blueprintPools,
    int entities,
    int contracts,
    @Nullable Long buildChangeNumber,
    @Nullable Instant lastAttemptAt,
    @Nullable ScmdbOutcome lastOutcome,
    @Nullable Instant lastSuccessAt,
    @Nullable Instant mismatchSince,
    @NotNull @Unmodifiable List<P4kCorrectionDto> corrections,
    @NotNull @Unmodifiable List<ScmdbDisableDto> disables) {

  /**
   * Copies the lists.
   *
   * @param setVersion the set's build
   * @param setReadAt when the set was read
   * @param blueprintRecords the blueprint entries
   * @param blueprintPools the pool entries
   * @param entities the entity entries
   * @param contracts the contract entries
   * @param buildChangeNumber the build looked for
   * @param lastAttemptAt the last read
   * @param lastOutcome its outcome
   * @param lastSuccessAt the last successful read
   * @param mismatchSince since when the set is not the build's
   * @param corrections the live scmdb corrections
   * @param disables the disabled addresses
   */
  public ScmdbStateDto {
    corrections = List.copyOf(corrections);
    disables = List.copyOf(disables);
  }

  /**
   * Reads the state row, the live scmdb corrections and the disables.
   *
   * @param state the state row, {@code null} before the first read
   * @param corrections the live scmdb corrections, oldest first
   * @param disables the disables, oldest first
   * @return the DTO
   */
  @NotNull
  static ScmdbStateDto of(
      @Nullable ScmdbState state,
      @NotNull List<P4kCorrection> corrections,
      @NotNull List<ScmdbDisable> disables) {
    List<P4kCorrectionDto> live = corrections.stream().map(P4kCorrectionDto::of).toList();
    List<ScmdbDisableDto> rows = disables.stream().map(ScmdbDisableDto::of).toList();
    if (state == null) {
      return new ScmdbStateDto(null, null, 0, 0, 0, 0, null, null, null, null, null, live, rows);
    }
    return new ScmdbStateDto(
        state.getSetVersion(),
        state.getSetReadAt(),
        state.getBlueprintRecords(),
        state.getBlueprintPools(),
        state.getEntities(),
        state.getContracts(),
        state.getBuildChangeNumber(),
        state.getLastAttemptAt(),
        state.getLastOutcome(),
        state.getLastSuccessAt(),
        state.getMismatchSince(),
        live,
        rows);
  }
}
