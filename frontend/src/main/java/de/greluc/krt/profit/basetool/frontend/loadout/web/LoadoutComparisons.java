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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutShareBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.BasisChoice;
import de.greluc.krt.profit.basetool.frontend.loadout.model.BasisOption;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ComparableLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ComparisonPanel;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutBasis;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutComparisonRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/** Offers what the values can be compared with and reads the chosen basis (REQ-LCALC-008). */
@Component
@RequiredArgsConstructor
@Slf4j
class LoadoutComparisons {

  private static final String BASIS = "loadout.basis.";

  private final LoadoutBackendClient loadouts;
  private final LoadoutShareBackendClient shares;
  private final MessageSource messages;

  /**
   * Lists the member's stored loadouts of the type of a ship.
   *
   * @param shipId the ship
   * @return the loadouts, none when they cannot be read
   */
  @NotNull
  @Unmodifiable
  List<ComparableLoadoutDto> stored(@NotNull UUID shipId) {
    List<ComparableLoadoutDto> stored =
        SectionFallback.load(
            log, "loadout-comparable", () -> loadouts.comparable(shipId), List.of());
    return stored == null ? List.of() : List.copyOf(stored);
  }

  /**
   * Computes the chosen basis.
   *
   * @param shipId the ship
   * @param choice the basis, or {@code null} for no comparison
   * @param onView the loadout on view, unsaved changes included
   * @return the values, or {@code null} without a basis or when it cannot be read
   */
  @Nullable
  LoadoutValuesDto values(
      @NotNull UUID shipId, @Nullable BasisChoice choice, @NotNull LoadoutPreviewRequest onView) {
    if (choice == null) {
      return null;
    }
    LoadoutComparisonRequest request =
        new LoadoutComparisonRequest(
            choice.basis(), choice.loadoutId(), onView.entries(), onView.assignments());
    return SectionFallback.load(
        log, "loadout-basis", () -> loadouts.compare(shipId, request), null);
  }

  /**
   * Words the choice. The loadout on view stands for its saved state.
   *
   * @param stored the stored loadouts on offer
   * @param loadoutId the loadout on view
   * @param shipId its ship
   * @param choice the basis, or {@code null} for no comparison
   * @param values the values of the basis, or {@code null} when they could not be read
   * @param locale the page's language
   * @return the choice with its options
   */
  @NotNull
  ComparisonPanel panel(
      @NotNull List<ComparableLoadoutDto> stored,
      @NotNull UUID loadoutId,
      @NotNull UUID shipId,
      @Nullable BasisChoice choice,
      @Nullable LoadoutValuesDto values,
      @NotNull Locale locale) {
    List<BasisOption> options = new ArrayList<>();
    options.add(fixed(LoadoutBasis.DEFAULT, locale));
    options.add(fixed(LoadoutBasis.WITHOUT_QUALITY, locale));
    for (ComparableLoadoutDto loadout : stored) {
      options.add(
          new BasisOption(
              loadout.loadoutId().toString(), name(loadout, loadoutId, shipId, locale)));
    }
    return offered(options, choice, values);
  }

  /**
   * Words the choice on the page of a shared loadout: the default loadout and the reader's own ones
   * of the ship type (REQ-LOADOUT-038).
   *
   * @param shipTypeId the ship type of the share
   * @param choice the basis, or {@code null} for no comparison
   * @param values the values of the basis, or {@code null} when it gives none
   * @param locale the page's language
   * @return the choice with its options, without the own loadouts when they cannot be read
   */
  @NotNull
  ComparisonPanel sharePanel(
      @NotNull UUID shipTypeId,
      @Nullable BasisChoice choice,
      @Nullable LoadoutValuesDto values,
      @NotNull Locale locale) {
    List<ComparableLoadoutDto> own =
        SectionFallback.load(
            log, "loadout-share-comparable", () -> shares.comparable(shipTypeId), List.of());
    List<BasisOption> options = new ArrayList<>();
    options.add(fixed(LoadoutBasis.DEFAULT, locale));
    if (own != null) {
      own.forEach(loadout ->
          options.add(new BasisOption(loadout.loadoutId().toString(), ownName(loadout, locale))));
    }
    return offered(options, choice, values);
  }

  private static @NotNull ComparisonPanel offered(
      @NotNull List<BasisOption> options,
      @Nullable BasisChoice choice,
      @Nullable LoadoutValuesDto values) {
    return new ComparisonPanel(
        options, choice == null ? null : choice.value(), choice != null && values == null);
  }

  private @NotNull String ownName(@NotNull ComparableLoadoutDto loadout, @NotNull Locale locale) {
    String ship = loadout.shipName();
    return ship == null || ship.isBlank()
        ? loadout.name()
        : text("ofShip", locale, loadout.name(), ship);
  }

  private @NotNull BasisOption fixed(@NotNull LoadoutBasis basis, @NotNull Locale locale) {
    return new BasisOption(basis.name(), text(basis.name(), locale));
  }

  private @NotNull String name(
      @NotNull ComparableLoadoutDto loadout,
      @NotNull UUID loadoutId,
      @NotNull UUID shipId,
      @NotNull Locale locale) {
    if (loadout.loadoutId().equals(loadoutId)) {
      return text("saved", locale, loadout.name());
    }
    if (loadout.shipId().equals(shipId)) {
      return loadout.name();
    }
    String ship = loadout.shipName();
    return ship == null || ship.isBlank()
        ? text("otherShip", locale, loadout.name())
        : text("ofShip", locale, loadout.name(), ship);
  }

  private @NotNull String text(
      @NotNull String key, @NotNull Locale locale, @NotNull Object... arguments) {
    return messages.getMessage(BASIS + key, arguments, locale);
  }
}
