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

import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLimits;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.Nullable;

/**
 * One slot a member set in a loadout (REQ-LOADOUT-003). The loadout's equipment counter guards it,
 * so it has none of its own.
 */
@Entity
@Table(name = "ship_loadout_entry")
@Getter
@Setter
@NoArgsConstructor
public class LoadoutEntry {

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The loadout, a {@code ship_loadout.id}. */
  @Column(name = "loadout_id", nullable = false, updatable = false)
  private UUID loadoutId;

  /** The slot's path as the catalogue spells it. */
  @Column(name = "slot_path", nullable = false, length = LoadoutLimits.MAX_SLOT_PATH)
  private String slotPath;

  /** The part, a {@code game_item.id}, or {@code null} for a slot the member emptied. */
  @Nullable
  @Column(name = "item_id")
  private UUID itemId;

  /** How the member got the part, or {@code null} for a slot the member emptied. */
  @Nullable
  @Enumerated(EnumType.STRING)
  @Column(name = "acquisition", length = 16)
  private Acquisition acquisition;

  /** The P4K GUID of the blueprint a crafted part was made from, or {@code null}. */
  @Nullable
  @Column(name = "blueprint_guid")
  private UUID blueprintGuid;

  /** The qualities of a crafted part that differ from 500. */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "qualities", columnDefinition = "jsonb", nullable = false)
  private List<StoredQuality> qualities = List.of();
}
