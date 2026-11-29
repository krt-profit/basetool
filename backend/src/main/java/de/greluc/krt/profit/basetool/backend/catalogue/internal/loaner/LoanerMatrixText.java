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

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.UnmodifiableView;

/**
 * One distinct ship or loaner text of the kept revisions and what an administrator decided about it
 * (REQ-HANGAR-027). The decision holds for every revision with the same text; the text's own {@code
 * version} lets two administrators collide only on the same text.
 */
@Entity
@Table(name = "loaner_matrix_text")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoanerMatrixText {

  /** Stable identity, generated on persist. */
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** Optimistic-lock counter of this text's resolution and mapping. */
  @Version private Long version;

  /** The cell the text comes from. */
  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 8)
  private LoanerTextKind kind;

  /** The text as the article writes it, at most 200 characters. */
  @Column(nullable = false, length = 200)
  private String text;

  /** What an administrator decided. */
  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private LoanerTextResolution resolution;

  /** The ship types a confirmed text maps to; empty for an open or ignored one. */
  @ElementCollection
  @CollectionTable(
      name = "loaner_matrix_text_ship_type",
      joinColumns = @JoinColumn(name = "text_id"))
  @Column(name = "ship_type_id", nullable = false)
  @Getter(AccessLevel.NONE)
  private Set<UUID> shipTypeIds = new HashSet<>();

  /**
   * Starts an open text.
   *
   * @param kind the cell the text comes from
   * @param text the text as the article writes it
   * @return the unsaved open text
   */
  static @NotNull LoanerMatrixText open(@NotNull LoanerTextKind kind, @NotNull String text) {
    LoanerMatrixText open = new LoanerMatrixText();
    open.kind = kind;
    open.text = text;
    open.resolution = LoanerTextResolution.OPEN;
    return open;
  }

  /**
   * Returns the ship types the text maps to.
   *
   * @return a read-only view, empty unless the text is confirmed
   */
  public @NotNull @UnmodifiableView Set<UUID> getShipTypeIds() {
    return Collections.unmodifiableSet(shipTypeIds);
  }

  /**
   * Confirms the text with the ship types it maps to.
   *
   * @param mapped the ship types, at least one
   */
  void confirm(@NotNull Collection<UUID> mapped) {
    if (mapped.isEmpty()) {
      throw new IllegalArgumentException("A confirmed text maps to at least one ship type.");
    }
    resolution = LoanerTextResolution.CONFIRMED;
    shipTypeIds.clear();
    shipTypeIds.addAll(mapped);
  }

  /** Sets the text to ignore; it then maps to no ship type. */
  void ignore() {
    resolution = LoanerTextResolution.IGNORED;
    shipTypeIds.clear();
  }

  /**
   * Moves a mapping from a ship type merged away onto the one that stays (REQ-DATA-042).
   *
   * @param retiredId the ship type merged away
   * @param survivorId the ship type that stays
   */
  void repoint(@NotNull UUID retiredId, @NotNull UUID survivorId) {
    if (shipTypeIds.remove(retiredId)) {
      shipTypeIds.add(survivorId);
    }
  }
}
