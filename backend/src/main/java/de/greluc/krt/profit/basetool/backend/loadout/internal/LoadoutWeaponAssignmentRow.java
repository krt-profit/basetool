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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLimits;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Who fires one top mount in a loadout (REQ-LOADOUT-010). The loadout's equipment counter guards
 * it, so it has none of its own.
 */
@Entity
@Table(name = "ship_loadout_weapon_assignment")
@Getter
@Setter
@NoArgsConstructor
public class LoadoutWeaponAssignmentRow {

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The loadout, a {@code ship_loadout.id}. */
  @Column(name = "loadout_id", nullable = false, updatable = false)
  private UUID loadoutId;

  /** The slot's path as the catalogue spelled it. */
  @Column(name = "slot_path", nullable = false, length = LoadoutLimits.MAX_SLOT_PATH)
  private String slotPath;

  /** Who fires it. */
  @Enumerated(EnumType.STRING)
  @Column(name = "assignment", nullable = false, length = 16)
  private WeaponAssignment assignment;
}
