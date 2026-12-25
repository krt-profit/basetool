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
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A committed catalogue change whose loadouts wait to be compared once more (REQ-LXCH-003). {@link
 * LoadoutStatusRecheckRepository} writes and removes it.
 */
@Entity
@Table(name = "loadout_status_recheck")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class LoadoutStatusRecheck {

  /** The recheck's id. */
  @Id
  @Column(name = "id", nullable = false, insertable = false, updatable = false)
  private UUID id;

  /** The {@link LoadoutsJudged} as JSON. */
  @Column(name = "judged", nullable = false, insertable = false, updatable = false)
  private String judged;

  /** When the change noted it. */
  @Column(name = "noted_at", nullable = false, insertable = false, updatable = false)
  private Instant notedAt;
}
