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

import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * One directed jump tunnel UEX lists, bound to its gateway orbits and their star systems
 * (REQ-TRADE-028). Written only by {@link UexJumpPointSyncService}.
 */
@Entity
@Table(name = "jump_point_edge")
@Getter
@Setter
@ToString(of = "id")
@NoArgsConstructor
public class JumpPointEdge extends AbstractEntity<UUID> {

  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The system the tunnel leads from. */
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "origin_star_system_id", nullable = false)
  private StarSystem originStarSystem;

  /** The gateway orbit the tunnel leads from. */
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "origin_orbit_id", nullable = false)
  private Orbit originOrbit;

  /** The system the tunnel leads to. */
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "destination_star_system_id", nullable = false)
  private StarSystem destinationStarSystem;

  /** The gateway orbit the tunnel leads to. */
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "destination_orbit_id", nullable = false)
  private Orbit destinationOrbit;
}
