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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.shared;

import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteLabel;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A frozen copy of a route behind a share code; nothing changes it (REQ-TRADE-087). */
@Entity
@Table(name = "trade_route_shared")
@Getter
@Setter
@NoArgsConstructor
public class SharedRoute extends AbstractEntity<UUID> {

  /** Surrogate primary key, assigned by Hibernate before insert; the target of its share code. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The member who shares it; the row is deleted with the member. */
  @Column(name = "user_id", nullable = false, updatable = false)
  private UUID userId;

  /** What the member calls it; recipients see it. */
  @Column(nullable = false, updatable = false, length = RouteLabel.MAX_NAME)
  private String name;

  /** The request and the snapshot, without anything that leads to a member's ship. */
  @Embedded private RouteContent content;
}
