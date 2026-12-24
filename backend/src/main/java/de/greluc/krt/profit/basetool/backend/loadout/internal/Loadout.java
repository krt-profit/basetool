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

import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import de.greluc.krt.profit.basetool.backend.loadout.api.ErkulLink;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLimits;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.jetbrains.annotations.Nullable;

/**
 * One named loadout of a hangar ship (REQ-LOADOUT-001). Its owner is the ship's owner.
 *
 * <p>The parts a client edits carry a counter each and change through guarded statements of {@link
 * LoadoutRepository}, never through a dirty entity (REQ-LOADOUT-015).
 */
@Entity
@Table(name = "ship_loadout")
@Getter
@Setter
@NoArgsConstructor
public class Loadout extends AbstractEntity<UUID> {

  /** The longest Build version, as the import runs store it. */
  private static final int MAX_BUILD_VERSION = 64;

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The hangar ship, a {@code ship.id}. */
  @Column(name = "ship_id", nullable = false, updatable = false)
  private UUID shipId;

  /** Which of the ship's ten places the loadout takes, from 1; no order of display. */
  @Column(nullable = false, updatable = false)
  private int place;

  /** The name, unique per ship ignoring case. */
  @Column(nullable = false, length = LoadoutLimits.MAX_NAME)
  private String name;

  /** The link to a build on erkul.games, or {@code null}; nothing requests it (ADR-0492). */
  @Column(name = "erkul_url", length = ErkulLink.MAX_LENGTH)
  @Nullable
  private String erkulUrl;

  /** The counter of {@link #name} and {@link #erkulUrl}. */
  @Column(name = "label_version", nullable = false)
  private long labelVersion;

  /** The paint, a {@code game_item.id}, or {@code null} for the factory one. */
  @Column(name = "paint_item_id")
  @Nullable
  private UUID paintItemId;

  /**
   * The Build of the last applied P4K import when slots or paint were last saved, or {@code null}
   * before the first save.
   */
  @Column(name = "build_version", length = MAX_BUILD_VERSION)
  @Nullable
  private String buildVersion;

  /** The counter of {@link #paintItemId} and the rows of {@link LoadoutEntry}. */
  @Column(name = "equipment_version", nullable = false)
  private long equipmentVersion;
}
