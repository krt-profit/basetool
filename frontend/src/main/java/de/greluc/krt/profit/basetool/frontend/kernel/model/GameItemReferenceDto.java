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

package de.greluc.krt.profit.basetool.frontend.kernel.model;

import java.util.Locale;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the backend {@code GameItemReferenceDto}: a slim reference to an orderable
 * finished item, with a ship component's type, size, grade and class (REQ-INV-064).
 *
 * @param id the game item's id
 * @param name the item's display name
 * @param kind the item kind name (e.g. {@code WEAPON})
 * @param componentType the {@code ShipComponentType} name, or {@code null} for a non-component
 * @param size the component size, or {@code null} when unknown or no component
 * @param grade the component grade, or {@code null} when unknown or no component
 * @param itemClass the {@code ShipComponentClass} name, or {@code null} when unknown or no
 *     component
 * @param noLongerInGame whether the P4K retired the item; the reference then shows the "no longer
 *     in the game" notice (REQ-P4K-013)
 * @param nameDe the item's German name, or {@code null} (REQ-P4K-023)
 */
@DtoMirror
public record GameItemReferenceDto(
    UUID id,
    String name,
    String kind,
    String componentType,
    Integer size,
    String grade,
    String itemClass,
    boolean noLongerInGame,
    @Nullable String nameDe)
    implements ComponentItemReference {

  /**
   * Builds a reference without a German name.
   *
   * @param id the game item's id
   * @param name the item's display name
   * @param kind the item kind name
   * @param componentType the component type, or {@code null}
   * @param size the component size, or {@code null}
   * @param grade the component grade, or {@code null}
   * @param itemClass the component class, or {@code null}
   * @param noLongerInGame whether the P4K retired the item
   */
  public GameItemReferenceDto(
      UUID id,
      String name,
      String kind,
      String componentType,
      Integer size,
      String grade,
      String itemClass,
      boolean noLongerInGame) {
    this(id, name, kind, componentType, size, grade, itemClass, noLongerInGame, null);
  }

  /**
   * Builds a reference without component data, for items that are no ship component.
   *
   * @param id the game item's id
   * @param name the item's display name
   * @param kind the item kind name
   */
  public GameItemReferenceDto(UUID id, String name, String kind) {
    this(id, name, kind, null, null, null, null);
  }

  /**
   * Builds a reference to an item still in the game.
   *
   * @param id the game item's id
   * @param name the item's display name
   * @param kind the item kind name
   * @param componentType the component type, or {@code null}
   * @param size the component size, or {@code null}
   * @param grade the component grade, or {@code null}
   * @param itemClass the component class, or {@code null}
   */
  public GameItemReferenceDto(
      UUID id,
      String name,
      String kind,
      String componentType,
      Integer size,
      String grade,
      String itemClass) {
    this(id, name, kind, componentType, size, grade, itemClass, false);
  }

  /**
   * Returns the name the page shows.
   *
   * @param locale the page locale
   * @return the German name on a German page when there is one, else the name
   */
  @Override
  public String displayName(@Nullable Locale locale) {
    return LocalisedNames.display(name, nameDe, locale);
  }
}
