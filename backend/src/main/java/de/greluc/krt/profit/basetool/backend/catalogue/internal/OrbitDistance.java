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
import jakarta.persistence.Column;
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
 * The distance UEX states from one orbit to another, the fallback of a leg whose end has no starmap
 * position (REQ-TRADE-010). Written only by {@link UexOrbitDistanceSyncService}.
 */
@Entity
@Table(name = "orbit_distance")
@Getter
@Setter
@ToString(of = "id")
@NoArgsConstructor
public class OrbitDistance extends AbstractEntity<UUID> {

  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The system the origin orbit lies in. */
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "origin_star_system_id", nullable = false)
  private StarSystem originStarSystem;

  /** The orbit the distance starts at. */
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "origin_orbit_id", nullable = false)
  private Orbit originOrbit;

  /** The system the destination orbit lies in. */
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "destination_star_system_id", nullable = false)
  private StarSystem destinationStarSystem;

  /** The orbit the distance ends at. */
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "destination_orbit_id", nullable = false)
  private Orbit destinationOrbit;

  /** The distance in whole gigametres. */
  @Column(name = "distance_gm", nullable = false)
  private int distanceGm;
}
