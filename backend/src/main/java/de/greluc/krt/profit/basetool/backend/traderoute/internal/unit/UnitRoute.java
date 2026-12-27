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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.unit;

import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.platform.api.TenantScoped;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteLabel;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.jetbrains.annotations.Nullable;

/**
 * A route in an org unit's list. Label and content carry a counter each; every write locks the row
 * first, so that a write to the one never collides with a write to the other (REQ-TRADE-082).
 */
@TenantScoped("owningOrgUnit")
@Entity
@Table(name = "trade_route_unit")
@Getter
@Setter
@NoArgsConstructor
class UnitRoute extends AbstractEntity<UUID> {

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The unit that keeps the route; it never changes. */
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "owning_org_unit_id", nullable = false, updatable = false)
  private OrgUnit owningOrgUnit;

  /** The member who added the route, or {@code null} once the account is gone. */
  @Column(name = "contributor_id", updatable = false)
  @Nullable
  private UUID contributorId;

  /** What the unit calls it. */
  @Column(nullable = false, length = RouteLabel.MAX_NAME)
  private String name;

  /** The note the unit reads, or {@code null}. */
  @Column(length = RouteLabel.MAX_NOTE)
  @Nullable
  private String note;

  /** The counter of {@link #name} and {@link #note}. */
  @Column(name = "label_version", nullable = false)
  private long labelVersion;

  /** The counter of {@link #content}. */
  @Column(name = "content_version", nullable = false)
  private long contentVersion;

  /** When {@link #content} was stored. */
  @Column(name = "snapshot_at", nullable = false)
  private Instant snapshotAt;

  /** The request and the snapshot. */
  @Embedded private RouteContent content;
}
