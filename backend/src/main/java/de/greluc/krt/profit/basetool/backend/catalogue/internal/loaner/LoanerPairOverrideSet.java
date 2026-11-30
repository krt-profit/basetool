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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The overrides that overrule the article, read once per trigger or page (REQ-HANGAR-038): the
 * effective pairs are a reading's pairs without those set to {@link
 * LoanerPairSetting#DO_NOT_GRANT}, plus those set to {@link LoanerPairSetting#GRANT}.
 *
 * @param settings the setting of every overridden pair, never {@link LoanerPairSetting#AUTOMATIC}
 */
record LoanerPairOverrideSet(@NotNull @Unmodifiable Map<LoanerPair, LoanerPairSetting> settings) {

  /**
   * Copies the settings so the set stays immutable.
   *
   * @param settings the setting of every overridden pair
   */
  LoanerPairOverrideSet {
    settings = Map.copyOf(settings);
  }

  /**
   * Collects the overrides that overrule the article.
   *
   * @param overrides the stored overrides; automatic ones are left out
   * @return their settings by pair
   */
  static @NotNull LoanerPairOverrideSet of(@NotNull Collection<LoanerPairOverride> overrides) {
    return new LoanerPairOverrideSet(
        overrides.stream()
            .filter(override -> override.getSetting().overrides())
            .collect(Collectors.toMap(LoanerPairOverride::pair, LoanerPairOverride::getSetting)));
  }

  /**
   * Builds the effective pairs of a reading for the given granting types.
   *
   * @param article the pairs the reading names
   * @param asked the granting types asked about
   * @return the reading's pairs of those types not switched off, with the own entries of those
   *     types, each once
   */
  @NotNull
  Set<LoanerPair> effective(@NotNull Collection<LoanerPair> article, @NotNull Set<UUID> asked) {
    Set<LoanerPair> effective = new LinkedHashSet<>();
    article.stream()
        .filter(pair -> asked.contains(pair.shipTypeId()))
        .filter(pair -> settings.get(pair) != LoanerPairSetting.DO_NOT_GRANT)
        .forEach(effective::add);
    settings.forEach((pair, setting) -> {
      if (setting == LoanerPairSetting.GRANT && asked.contains(pair.shipTypeId())) {
        effective.add(pair);
      }
    });
    return effective;
  }
}
