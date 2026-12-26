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
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** A member's private note on a slot of a loadout, which no one else reads (REQ-LOADOUT-009). */
@Entity
@Table(name = "ship_loadout_note")
@Getter
@Setter
@NoArgsConstructor
public class LoadoutNote {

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

  /** The text. */
  @Column(name = "note", nullable = false, length = LoadoutLimits.MAX_NOTE)
  private String text;

  /** The counter of this note, echoed by the client that changes it. */
  @Version
  @Column(name = "version", nullable = false)
  private long version;

  /** When the note was written. */
  @CreationTimestamp
  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  /** When it was last changed. */
  @UpdateTimestamp
  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;
}
