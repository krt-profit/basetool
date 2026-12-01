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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.platform.api.TenantScoped;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.OptimisticLock;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.Nullable;

/**
 * Ship JPA entity. Updates write only the changed columns, so an edit of the ship's fields never
 * overwrites a concurrent change of its org unit (ADR-0258).
 */
@TenantScoped("owningOrgUnit")
@Entity
@DynamicUpdate
@Getter
@Setter
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class Ship extends AbstractEntity<UUID> {

  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  @Nullable private String name;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "ship_type_id", nullable = false)
  @ToString.Exclude
  private ShipType shipType;

  @Pattern(
      regexp = "^(0|([1-9]|[1-9][0-9]|1[0-1][0-9]|120)|LTI)$",
      message = "{validation.insurance.pattern}")
  @Nullable
  private String insurance;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "location_id")
  @ToString.Exclude
  @Nullable
  private Location location;

  private boolean fitted;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "owner_id", nullable = false)
  @ToString.Exclude
  private User owner;

  /**
   * Org-unit owner of this ship, or {@code null} for an ownerless personal ship. Such a ship is
   * visible and editable only by its {@link #owner} (plus admins in all-scopes mode) and never
   * appears in an org unit's hangar. Stamped at creation; changed afterwards only through {@link
   * ShipRepository#changeOwningOrgUnitIfVersionMatches}, guarded by {@link #owningOrgUnitVersion}
   * (REQ-HANGAR-009, ADR-0258), or on a row locked by {@link ShipRepository#lockAllByIdOrderById}
   * together with a bump of that counter (REQ-HANGAR-010).
   */
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "owning_org_unit_id", nullable = true)
  @OptimisticLock(excluded = true)
  @Nullable
  private OrgUnit owningOrgUnit;

  /**
   * Optimistic counter of {@link #owningOrgUnit}, independent of the row {@code @Version}: a unit
   * change bumps only this counter and an edit of the other fields never bumps it (ADR-0258).
   */
  @Column(name = "owning_org_unit_version", nullable = false)
  @OptimisticLock(excluded = true)
  private long owningOrgUnitVersion;

  /** RSI pledge id the ship belongs to, from a hangar import (REQ-HANGAR-015). */
  @Column(name = "pledge_id", length = 32)
  @OptimisticLock(excluded = true)
  @Nullable
  private String pledgeId;

  /** Date the pledge was bought, from a hangar import. */
  @Column(name = "pledge_date")
  @OptimisticLock(excluded = true)
  @Nullable
  private LocalDate pledgeDate;

  /** Price of the whole pledge, from a hangar import; shared by every ship of the pledge. */
  @Column(name = "pledge_cost", precision = 12, scale = 2)
  @OptimisticLock(excluded = true)
  @Nullable
  private BigDecimal pledgeCost;

  /** ISO currency code of {@link #pledgeCost}, e.g. {@code "USD"}. */
  @Column(name = "pledge_cost_currency", length = 3)
  @OptimisticLock(excluded = true)
  @Nullable
  private String pledgeCostCurrency;

  /** Whether RSI lets the pledge be melted, from a hangar import. */
  @Column(name = "meltable")
  @OptimisticLock(excluded = true)
  @Nullable
  private Boolean meltable;

  /** Whether RSI lets the pledge be gifted, from a hangar import. */
  @Column(name = "giftable")
  @OptimisticLock(excluded = true)
  @Nullable
  private Boolean giftable;

  /**
   * The origin the owner or an admin chose, part of the row {@code @Version} (REQ-HANGAR-017). It
   * counts only while the ship is not {@link #originLocked}; read it through {@link
   * #effectiveOrigin()}.
   */
  @Enumerated(EnumType.STRING)
  @Column(name = "origin", nullable = false, length = 16)
  private ShipOrigin origin = ShipOrigin.UNKNOWN;

  /**
   * Whether a file import or a pledge id fixed the origin to {@link ShipOrigin#PLEDGE}. Written
   * only by the import and outside the row {@code @Version}, so an import never 409s an edit
   * (ADR-0295).
   */
  @Column(name = "origin_locked", nullable = false)
  @OptimisticLock(excluded = true)
  private boolean originLocked;

  /**
   * The distinct types of the owner's own ships that grant this loaner, as the reconciler last
   * computed them (REQ-HANGAR-036); empty for a ship that is no loaner. Only the reconciler writes
   * them, through its own statements, so the entity reads them and never writes them.
   */
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(
      name = "loaner_granting_types",
      nullable = false,
      insertable = false,
      updatable = false,
      columnDefinition = "uuid[]")
  @OptimisticLock(excluded = true)
  @ToString.Exclude
  @Setter(AccessLevel.NONE)
  @Nullable
  private List<UUID> loanerGrantingTypes;

  /**
   * Returns the origin the ship reads as everywhere: {@link ShipOrigin#PLEDGE} while it is locked,
   * the chosen origin otherwise.
   *
   * @return the effective origin
   */
  public ShipOrigin effectiveOrigin() {
    return ShipOrigin.effective(origin, originLocked);
  }

  /**
   * Whether the row is a loaner the system keeps from the member's ships, which no member writes
   * into existence, retypes or deletes (REQ-HANGAR-035).
   *
   * @return {@code true} for the origin {@link ShipOrigin#LOANER}
   */
  public boolean isLoaner() {
    return origin == ShipOrigin.LOANER;
  }

  /**
   * Reads the owning org unit's id without initialising the lazy reference.
   *
   * @return the unit's id, or {@code null} for a ship in no unit
   */
  public @Nullable UUID owningOrgUnitId() {
    return owningOrgUnit == null ? null : owningOrgUnit.getId();
  }

  /**
   * Whether the stored insurance fits the row, checked by Bean Validation on every write: a loaner
   * has none, every other ship a non-blank one.
   *
   * @return {@code true} when a loaner has no insurance or another ship a non-blank one
   */
  @AssertTrue(message = "{validation.insurance.required}")
  public boolean isInsuranceFitting() {
    return isLoaner() ? insurance == null : insurance != null && !insurance.isBlank();
  }
}
