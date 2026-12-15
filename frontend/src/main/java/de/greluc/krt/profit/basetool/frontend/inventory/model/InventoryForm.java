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

package de.greluc.krt.profit.basetool.frontend.inventory.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.Data;

/**
 * Form-binding object of the Lager booking form: one or more {@link Entry entries}, each in
 * material mode ({@code materialId} + {@code quality}) or item mode ({@code gameItemId},
 * REQ-INV-029), and the fields every entry of the booking shares (REQ-INV-073).
 *
 * <p>Exactly one catalog reference per entry must be set, enforced by {@code
 * InventoryBookInForms#validateCatalogModes}; allocations are accepted only for a booking of one
 * entry.
 */
@Data
public class InventoryForm {

  /** The most entries one booking carries, the backend's limit of a booking (REQ-INV-073). */
  public static final int MAX_ENTRIES = 50;

  /** The entries of the booking in the order the member entered them; one at least. */
  @Valid
  @NotNull
  @Size(min = 1, max = MAX_ENTRIES)
  private List<Entry> entries = new ArrayList<>(List.of(new Entry()));

  private UUID jobOrderId;

  private UUID missionId;

  private UUID userId;

  private Boolean isGlobal;
  private Boolean personal = false;

  /**
   * Books the stock in as „gestohlen" (REQ-INV-053); offered only while the server switch allows
   * marking, and refused by the backend otherwise.
   */
  private Boolean stolen = false;

  private String source;

  private Long version;

  /**
   * Owner-picker output: the {@code OrgUnit} the new inventory rows land on, or {@code null} for
   * the backend to stamp the user's home Staffel.
   */
  private UUID owningOrgUnitId;

  /**
   * Per-action stock-merge opt-in (REQ-INV-026) for every SCU entry of the booking: the checkbox
   * the user ticks to merge each SCU book-in into a matching existing stack. Ignored for a {@code
   * PIECE} material (which always merges); defaults to {@code false} so an untouched SCU book-in
   * stays append-only.
   */
  private Boolean mergeStock = false;

  /**
   * Per-job-order earmarks entered in the create form (REQ-INV-027), bound from indexed params;
   * when empty the backend falls back to {@link #jobOrderId}.
   */
  private List<AllocationRow> jobOrderAllocations = new ArrayList<>();

  /** The mission counterpart of {@link #jobOrderAllocations} (falls back to {@link #missionId}). */
  private List<AllocationRow> missionAllocations = new ArrayList<>();

  /**
   * One entry of a booking: the catalog reference, its amount and its location. Mutable (Lombok
   * {@code @Data} no-arg constructor) so Spring MVC can grow the list during indexed form binding.
   */
  @Data
  public static class Entry {

    /** Material-mode catalog reference; {@code null} in item mode, XOR with {@link #gameItemId}. */
    private UUID materialId;

    /**
     * Item-mode catalog reference — the bookable {@code GameItem} picked via the {@code
     * remote-game-items} combobox (design §6.2/§6.6); {@code null} in material mode (XOR with
     * {@link #materialId}).
     */
    private UUID gameItemId;

    /**
     * Client-echoed display label of the picked game item. Purely presentational: the remote item
     * picker has no preloaded option list and no by-id resolve endpoint, so the page JS mirrors the
     * committed combobox label into this hidden field and a classic-path validation redisplay seeds
     * the picker's single option from it (falling back to the raw id). Never sent to the backend.
     */
    private String gameItemName;

    /** The location the entry is stored at. */
    @NotNull private UUID locationId;

    /**
     * Material quality grade (0–1000). Required in material mode (enforced as a cross-field rule of
     * the booking form), absent in item mode — item rows have no quality dimension.
     */
    @Min(0)
    @Max(1000)
    private Integer quality;

    /** The amount booked in, in SCU or in pieces by the catalog entry's quantity type. */
    @NotNull
    @Min(0)
    private Double amount;
  }

  /**
   * One split-at-check-in earmark row: a job-order / mission target and the amount of the new entry
   * to assign to it. Mutable (Lombok {@code @Data} no-arg constructor) so Spring MVC can grow the
   * list during indexed form binding.
   */
  @Data
  public static class AllocationRow {
    private UUID targetId;
    private Double amount;

    /** Explicit matching contribution selected for this ordinary check-in. */
    private UUID provisionClaimId;

    /** Observed contribution version; never inferred from the selected stock owner. */
    private Long provisionClaimVersion;
  }
}
