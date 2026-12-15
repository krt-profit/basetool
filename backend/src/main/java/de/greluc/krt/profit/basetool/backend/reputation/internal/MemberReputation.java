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

package de.greluc.krt.profit.basetool.backend.reputation.internal;

import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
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

/**
 * The standing a member holds in one reputation scope of one faction (REQ-REP-002). Each row
 * carries its own version, so a write to one scope never conflicts with a write to another.
 */
@Entity
@Table(name = "member_reputation")
@Getter
@Setter
@NoArgsConstructor
public class MemberReputation extends AbstractEntity<UUID> {

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The member, an {@code app_user.id}. */
  @Column(name = "user_id", nullable = false, updatable = false)
  private UUID userId;

  /** The faction, a {@code faction_reputation.id}. */
  @Column(name = "faction_reputation_id", nullable = false, updatable = false)
  private UUID factionReputationId;

  /** The scope, a {@code reputation_scope.id}. */
  @Column(name = "scope_id", nullable = false, updatable = false)
  private UUID scopeId;

  /** The standing the member holds, a {@code reputation_standing.id}. */
  @Column(name = "standing_id", nullable = false)
  private UUID standingId;
}
