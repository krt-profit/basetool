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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.jetbrains.annotations.Nullable;

/**
 * What the catalogue states about who fires a turret or mount (REQ-P4K-119), written by the P4K
 * import only; a turret it states nothing about has no row.
 */
@Entity
@Table(name = "game_item_pilot_control")
@Getter
@ToString
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class GameItemPilotControl implements GameItemValueRow<PilotControlValues> {

  /** The turret or mount. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @Column(name = "game_item_id", nullable = false)
  private UUID gameItemId;

  /** The values the catalogue states. */
  @Getter(onMethod_ = @__(@Override))
  @Embedded
  private PilotControlValues values;

  /** The strictest origin of the values, or {@code null} while unattested (REQ-P4K-085). */
  @Getter(onMethod_ = @__(@Override))
  @Nullable
  @Enumerated(EnumType.STRING)
  @Column(name = "p4k_value_origin", length = 16)
  private P4kValueOrigin p4kValueOrigin;
}
