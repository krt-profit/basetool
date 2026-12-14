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

package de.greluc.krt.profit.basetool.frontend.reputation.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import de.greluc.krt.profit.basetool.frontend.kernel.model.LocalisedNames;
import java.util.Locale;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the backend {@code MemberReputationStandingDto}: one standing of a scope's
 * ladder (REQ-REP-001).
 *
 * @param id the {@code reputation_standing.id}
 * @param name the English name, a game text
 * @param nameDe the German name, or {@code null} while the game localises none
 * @param gated whether the game gates the step up to this standing
 */
@DtoMirror
public record MemberReputationStandingDto(
    @NotNull UUID id, @NotNull String name, @Nullable String nameDe, boolean gated) {

  /**
   * Returns the name the page shows (REQ-P4K-023).
   *
   * @param locale the page locale
   * @return the name {@link LocalisedNames#display(String, String, Locale)} picks
   */
  public @NotNull String displayName(@Nullable Locale locale) {
    return LocalisedNames.display(name, nameDe, locale);
  }
}
