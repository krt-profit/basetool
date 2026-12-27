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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * The mark that three members reported a value off in the same direction (REQ-LCALC-011). It holds
 * for its Build and formula version only and outlives the reports.
 */
@Entity
@Table(name = "loadout_disputed_value")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DisputedValue {

  /**
   * The value the mark stands on; a newer mark of the same one replaces it.
   *
   * @param shipTypeId the ship type
   * @param value the value
   */
  @Embeddable
  public record Key(
      @Column(name = "ship_type_id", nullable = false) UUID shipTypeId,
      @Enumerated(EnumType.STRING) @Column(name = "value_kind", nullable = false, length = 30)
          LoadoutValueKind value) {}

  /** The value. */
  @EmbeddedId private Key key;

  /** The Build. */
  @Column(name = "build_version", nullable = false, length = LoadoutValueReport.MAX_BUILD_VERSION)
  private String buildVersion;

  /** The version of the formula contract. */
  @Column(name = "formula_version", nullable = false)
  private int formulaVersion;

  /** When the mark was set. */
  @Column(name = "marked_at", nullable = false)
  private Instant markedAt;
}
