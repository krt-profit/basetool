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

package de.greluc.krt.profit.basetool.backend.inventory.internal;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantityType;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockQuantityComposition;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockQuantityEvidence;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockQuantityFragment;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockRow;
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import de.greluc.krt.profit.basetool.backend.kernel.QualityValue;
import de.greluc.krt.profit.basetool.backend.kernel.ScuAmounts;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.platform.api.TenantScoped;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Transient;
import jakarta.validation.constraints.Min;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;

/**
 * One warehouse stock row, either a material row ({@link #material} and {@link #quality}) or a game
 * item row ({@link #gameItem}, no quality, whole units) (REQ-INV-029, ADR-0101). Exactly one
 * catalog reference is set.
 */
@TenantScoped("owningOrgUnit")
@Entity
@EntityListeners(InventoryRelocationListener.class)
@Getter
@Setter
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class InventoryItem extends AbstractEntity<UUID> implements StockRow {

  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  @Getter(onMethod_ = @__(@Override))
  @ManyToOne(optional = false, fetch = FetchType.LAZY)
  @JoinColumn(name = "user_id", nullable = false)
  @ToString.Exclude
  private User user;

  /**
   * The commodity this row stocks, or {@code null} for a game-item row (REQ-INV-029). {@code
   * optional = true} is load-bearing: it keeps Hibernate from turning implicit joins on {@code
   * i.material} into inner joins that drop game-item rows.
   */
  @Getter(onMethod_ = @__(@Override))
  @ManyToOne(optional = true, fetch = FetchType.LAZY)
  @JoinColumn(name = "material_id", nullable = true)
  @ToString.Exclude
  @Nullable
  private Material material;

  /**
   * The game item (catalog entry, blueprint output) this row stocks, or {@code null} for a material
   * row (REQ-INV-029, ADR-0101). Game-item rows carry no {@link #quality} and hold positive
   * whole-unit amounts; they follow the PIECE auto-merge rule of REQ-INV-026 and may be allocated
   * only to ITEM job orders requesting this game item (REQ-INV-031).
   */
  @Getter(onMethod_ = @__(@Override))
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "game_item_id", nullable = true)
  @ToString.Exclude
  @Nullable
  private GameItem gameItem;

  @Getter(onMethod_ = @__(@Override))
  @ManyToOne(optional = false, fetch = FetchType.LAZY)
  @JoinColumn(name = "location_id", nullable = false)
  @ToString.Exclude
  private Location location;

  /**
   * Stock quality (0–1000) of a material row; always {@code null} for a game-item row (items have
   * no quality dimension, REQ-INV-029). The pairing is DB-enforced via {@code
   * chk_inventory_item_quality_by_kind} (V220).
   */
  @Getter(onMethod_ = @__(@Override))
  @QualityValue
  @Column(nullable = true)
  @Nullable
  private Integer quality;

  @Getter(onMethod_ = @__(@Override))
  @Min(0)
  @Column(nullable = false)
  @Setter(AccessLevel.NONE)
  private Double amount;

  /** Complete ordered quantity evidence, including unverifiable restored quantity. */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "quantity_provenance", nullable = false, columnDefinition = "jsonb")
  @Getter(AccessLevel.NONE)
  @Setter(AccessLevel.NONE)
  private List<StockQuantityEvidence> quantityProvenance = List.of();

  /** Keeps deliberately moved-out quantity empty until the owning amount write completes. */
  @Transient
  @Getter(AccessLevel.NONE)
  @Setter(AccessLevel.NONE)
  @ToString.Exclude
  private boolean quantityAssigned;

  /**
   * Changes physical amount while retaining complete quantity evidence through reductions.
   *
   * @param amount the resulting physical amount
   */
  public void setAmount(@NotNull Double amount) {
    quantityProvenance =
        InventoryQuantityComposition.resized(getQuantityComposition(), ScuAmounts.toQuanta(amount))
            .parts();
    quantityAssigned = true;
    this.amount = amount;
  }

  /**
   * Returns only proved physical intervals eligible for an actual new contribution budget.
   *
   * @return known intervals without unverifiable restored quantity
   */
  public @NotNull List<StockQuantityFragment> getQuantityProvenance() {
    return getQuantityComposition().knownPhysical();
  }

  /**
   * Returns the complete ordered composition independently of earmarks and placement.
   *
   * @return all physical quantity evidence, including retained journal references
   */
  @JsonIgnore
  public @NotNull StockQuantityComposition getQuantityComposition() {
    if (!quantityAssigned
        && quantityProvenance.isEmpty()
        && amount != null
        && ScuAmounts.toQuanta(amount) > 0L) {
      StockQuantityComposition normalized =
          StockQuantityComposition.known(
              List.of(
                  new StockQuantityFragment(
                      id == null ? UUID.randomUUID() : id, 0L, ScuAmounts.toQuanta(amount))));
      if (id == null) {
        quantityProvenance = normalized.parts();
        quantityAssigned = true;
      }
      return normalized;
    }
    return new StockQuantityComposition(quantityProvenance);
  }

  /**
   * Assigns amount and complete proof without classifying the quantity as a new physical fact.
   *
   * @param amount the exact physical amount of the supplied evidence
   * @param quantity complete actual physical or journal-reference intervals
   */
  void replaceQuantity(double amount, @NotNull StockQuantityComposition quantity) {
    if (ScuAmounts.toQuanta(amount) != quantity.totalQuanta()) {
      throw new IllegalArgumentException(
          "Complete quantity evidence must match its physical amount");
    }
    quantityProvenance = InventoryQuantityComposition.validated(quantity).parts();
    this.amount = ScuAmounts.roundToScuScale(amount);
    quantityAssigned = true;
  }

  /**
   * Moves the deterministic leading quantity into an unsaved split row.
   *
   * @param target the split row
   * @param amount the quantity moved
   */
  void moveQuantityTo(@NotNull InventoryItem target, double amount) {
    InventoryQuantityComposition.Partition partition =
        InventoryQuantityComposition.partition(
            getQuantityComposition(), ScuAmounts.toQuanta(amount));
    quantityProvenance = partition.remaining().parts();
    quantityAssigned = true;
    target.replaceQuantity(amount, partition.taken());
  }

  /**
   * Retains a merge victim's physical quantity intervals on this surviving row.
   *
   * @param victim the row that will be removed
   */
  void mergeQuantityFrom(@NotNull InventoryItem victim) {
    List<StockQuantityEvidence> combined = new ArrayList<>(getQuantityComposition().parts());
    combined.addAll(victim.getQuantityComposition().parts());
    quantityProvenance = InventoryQuantityComposition.canonical(combined).parts();
    quantityAssigned = true;
  }

  @Getter(onMethod_ = @__(@Override))
  @Column(nullable = false)
  private Boolean personal = false;

  /**
   * Whether this stock is marked „gestohlen" (stolen cargo); part of the stock identity, so a
   * stolen and a legitimate row never share a stack or merge (REQ-INV-053).
   */
  @Getter(onMethod_ = @__(@Override))
  @Column(nullable = false)
  private Boolean stolen = false;

  /**
   * The job-order quantity slices of this entry (REQ-INV-027), written and deleted through it.
   * Their sum must stay at or below {@link #amount}; ordered by creation for deterministic
   * projections.
   */
  @OneToMany(mappedBy = "inventoryItem", cascade = CascadeType.ALL, orphanRemoval = true)
  @BatchSize(size = 100)
  @OrderBy("createdAt ASC, id ASC")
  @ToString.Exclude
  @Getter(AccessLevel.NONE)
  private List<InventoryJobOrderAllocation> jobOrderAllocations = new ArrayList<>();

  /**
   * Returns the job-order slices as a read-only view; a slice is added or removed only through
   * {@link #addJobOrderAllocation}, {@link #removeJobOrderAllocation} and {@link
   * #removeJobOrderAllocationsIf}.
   *
   * @return the unmodifiable view of the slices, oldest first
   */
  @NotNull
  @UnmodifiableView
  public List<InventoryJobOrderAllocation> getJobOrderAllocations() {
    return Collections.unmodifiableList(jobOrderAllocations);
  }

  /**
   * Adds a job-order slice to this entry.
   *
   * @param slice the slice, already pointing at this entry
   */
  public void addJobOrderAllocation(@NotNull InventoryJobOrderAllocation slice) {
    jobOrderAllocations.add(slice);
  }

  /**
   * Removes a job-order slice from this entry; the orphan removal deletes its row.
   *
   * @param slice the slice
   * @return {@code true} when the entry held the slice
   */
  public boolean removeJobOrderAllocation(@NotNull InventoryJobOrderAllocation slice) {
    return jobOrderAllocations.remove(slice);
  }

  /**
   * Removes every job-order slice the filter matches; the orphan removal deletes their rows.
   *
   * @param filter selects the slices to remove
   * @return {@code true} when a slice was removed
   */
  public boolean removeJobOrderAllocationsIf(
      @NotNull Predicate<? super InventoryJobOrderAllocation> filter) {
    return jobOrderAllocations.removeIf(filter);
  }

  /**
   * The mission quantity slices of this entry (Variante C, REQ-INV-027) — the mission counterpart
   * of {@link #jobOrderAllocations}, split independently; the sum of the slice amounts must stay ≤
   * {@link #amount}. Ordered by creation (id as tiebreaker) so the soak-compat single-value mission
   * projections in {@code InventoryItemMapper} are deterministic rather than bag-order dependent.
   */
  @OneToMany(mappedBy = "inventoryItem", cascade = CascadeType.ALL, orphanRemoval = true)
  @BatchSize(size = 100)
  @OrderBy("createdAt ASC, id ASC")
  @ToString.Exclude
  @Getter(AccessLevel.NONE)
  private List<InventoryMissionAllocation> missionAllocations = new ArrayList<>();

  /**
   * Returns the mission slices as a read-only view; a slice is added or removed only through {@link
   * #addMissionAllocation}, {@link #removeMissionAllocation} and {@link
   * #removeMissionAllocationsIf}.
   *
   * @return the unmodifiable view of the slices, oldest first
   */
  @NotNull
  @UnmodifiableView
  public List<InventoryMissionAllocation> getMissionAllocations() {
    return Collections.unmodifiableList(missionAllocations);
  }

  /**
   * Adds a mission slice to this entry.
   *
   * @param slice the slice, already pointing at this entry
   */
  public void addMissionAllocation(@NotNull InventoryMissionAllocation slice) {
    missionAllocations.add(slice);
  }

  /**
   * Removes a mission slice from this entry; the orphan removal deletes its row.
   *
   * @param slice the slice
   * @return {@code true} when the entry held the slice
   */
  public boolean removeMissionAllocation(@NotNull InventoryMissionAllocation slice) {
    return missionAllocations.remove(slice);
  }

  /**
   * Removes every mission slice the filter matches; the orphan removal deletes their rows.
   *
   * @param filter selects the slices to remove
   * @return {@code true} when a slice was removed
   */
  public boolean removeMissionAllocationsIf(
      @NotNull Predicate<? super InventoryMissionAllocation> filter) {
    return missionAllocations.removeIf(filter);
  }

  /**
   * The donation quantity slices of this entry (REQ-INV-057): what its owner pledged as a donation
   * and has not yet handed over. Split independently of the other two dimensions; the sum must stay
   * ≤ {@link #amount}.
   */
  @OneToMany(mappedBy = "inventoryItem", cascade = CascadeType.ALL, orphanRemoval = true)
  @BatchSize(size = 100)
  @OrderBy("createdAt ASC, id ASC")
  @ToString.Exclude
  @Getter(AccessLevel.NONE)
  private List<InventoryDonationAllocation> donationAllocations = new ArrayList<>();

  /**
   * Returns the donation slices as a read-only view; a slice is added or removed only through
   * {@link #addDonationAllocation} and {@link #removeDonationAllocation}.
   *
   * @return the unmodifiable view of the slices, oldest first
   */
  @UnmodifiableView
  public List<InventoryDonationAllocation> getDonationAllocations() {
    return Collections.unmodifiableList(donationAllocations);
  }

  /**
   * Adds a donation slice to this entry.
   *
   * @param slice the slice, already pointing at this entry
   */
  public void addDonationAllocation(InventoryDonationAllocation slice) {
    donationAllocations.add(slice);
  }

  /**
   * Removes a donation slice from this entry; the orphan removal deletes its row.
   *
   * @param slice the slice
   * @return {@code true} when the entry held the slice
   */
  public boolean removeDonationAllocation(InventoryDonationAllocation slice) {
    return donationAllocations.remove(slice);
  }

  @Column(name = "note", length = 1000)
  @Nullable
  private String note;

  /**
   * The org unit whose physical stock this row represents, or {@code null} for an ownerless
   * personal item visible only to its {@link #user} (and admins). Stamped via {@code
   * OrgUnitStampingService.resolveOrgUnitForPickerOutputNullable}.
   */
  @Getter(onMethod_ = @__(@Override))
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "owning_org_unit_id", nullable = true)
  @ToString.Exclude
  @Nullable
  private OrgUnit owningOrgUnit;

  /**
   * Rounds {@link #amount} to three decimals before every insert and update, so no internally
   * computed {@code double} value is stored with floating-point noise. Applied to every quantity
   * type, since it is a no-op for whole-number amounts.
   */
  @PrePersist
  @PreUpdate
  void roundAmountToScuScale() {
    if (amount != null) {
      amount = ScuAmounts.roundToScuScale(amount.doubleValue());
    }
  }

  /**
   * Tells whether the row counts whole units: a game-item row or a {@code PIECE} material row.
   *
   * @return {@code true} iff amounts on this row must be whole numbers
   */
  boolean countsWholeUnits() {
    return countsWholeUnits(getMaterial(), getGameItem());
  }

  /**
   * Tells whether stock of a catalogue entry counts whole units: a game item or a {@code PIECE}
   * material.
   *
   * @param material the material, or {@code null} for item stock
   * @param gameItem the game item, or {@code null} for material stock
   * @return {@code true} iff amounts of such stock must be whole numbers
   */
  static boolean countsWholeUnits(@Nullable Material material, @Nullable GameItem gameItem) {
    return gameItem != null
        || (material != null && material.getQuantityType() == QuantityType.PIECE);
  }

  /**
   * Builds the 400 detail for a fractional amount on this whole-unit row, naming its catalog kind.
   *
   * @return the catalog-appropriate problem detail
   */
  @NotNull
  String wholeUnitAmountDetail() {
    return getGameItem() != null
        ? "Amount must be a whole number for item stock"
        : "Amount must be a whole number for PIECE materials";
  }

  @Override
  public double jobOrderReserved() {
    return InventoryAllocations.sumJobOrder(this);
  }

  @Override
  public double missionReserved() {
    return InventoryAllocations.sumMission(this);
  }

  @Override
  public double donationReserved() {
    return InventoryAllocations.sumDonation(this);
  }

  @Override
  public boolean isEarmarkedForJobOrder(@NotNull UUID jobOrderId) {
    return InventoryAllocations.jobOrderSlice(this, jobOrderId) != null;
  }

  @Override
  public double jobOrderSliceAmount(@NotNull UUID jobOrderId) {
    InventoryJobOrderAllocation slice = InventoryAllocations.jobOrderSlice(this, jobOrderId);
    return slice == null || slice.getAmount() == null ? 0.0 : slice.getAmount();
  }
}
