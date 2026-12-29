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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.Locale;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A correction applied to a catalogue value on a member page.
 *
 * @param exportPath the affected field in the export
 * @param index the list position, if the correction addresses one
 * @param raw the latest raw value
 * @param reasonDe German explanation, if available
 * @param reasonEn English explanation, if available
 * @param source the origin of the correction
 * @param blueprintId the recipe that owns the correction, if applicable
 */
@DtoMirror
public record CatalogueCorrectionMarkerDto(
    String exportPath,
    @Nullable Integer index,
    String raw,
    @Nullable String reasonDe,
    @Nullable String reasonEn,
    Source source,
    @Nullable UUID blueprintId) {

  /** The source shown to members without identifying an individual. */
  public enum Source {
    /** A correction entered in the catalogue. */
    CURATOR,
    /** A correction from the scmdb list. */
    SCMDB
  }

  /**
   * Selects the explanation in the display language, falling back to the other language.
   *
   * @param locale the display locale
   * @return the available explanation, or {@code null} if neither is supplied
   */
  @Nullable
  public String reason(@NotNull Locale locale) {
    boolean german = Locale.GERMAN.getLanguage().equals(locale.getLanguage());
    String preferred = german ? reasonDe : reasonEn;
    return preferred == null || preferred.isBlank() ? (german ? reasonEn : reasonDe) : preferred;
  }

  /**
   * Identifies the affected field within its record.
   *
   * @return the path including the position for a list entry
   */
  @NotNull
  public String field() {
    return index == null ? exportPath : exportPath + "[" + index + "]";
  }
}
