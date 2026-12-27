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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoPurpose;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.jetbrains.annotations.Nullable;

/** One port of a ship type's default loadout, the P4K's port tree (REQ-P4K-040). */
@Entity
@Table(name = "ship_type_loadout_port")
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class ShipTypeLoadoutPort extends LoadoutPortColumns {

  /** The ship type whose default the tree describes. */
  @Column(name = "ship_type_id", nullable = false)
  private UUID shipTypeId;

  /**
   * What the ship uses the port's default cargo grid for (REQ-P4K-031), {@code null} when unknown
   * and for a port without a cargo grid.
   */
  @Getter(onMethod_ = @__(@Override))
  @Nullable
  @Enumerated(EnumType.STRING)
  @Column(name = "cargo_purpose", length = 16)
  private CargoPurpose cargoPurpose;

  /** The origin of the purpose, {@code null} when the last import did not confirm it. */
  @Getter(onMethod_ = @__(@Override))
  @Nullable
  @Enumerated(EnumType.STRING)
  @Column(name = "cargo_purpose_value_origin", length = 16)
  private P4kValueOrigin cargoPurposeValueOrigin;
}
