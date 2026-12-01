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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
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
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/** A member choice or global default mapping an external blueprint name to a catalogue product. */
@Entity
@Table(name = "blueprint_external_alias")
@Getter
@Setter
@ToString(exclude = "outputItem")
@NoArgsConstructor
@AllArgsConstructor
public class BlueprintExternalAlias extends AbstractEntity<UUID> {

  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** External catalogue the alias belongs to (currently {@code SCMDB}). */
  @Enumerated(EnumType.STRING)
  @Column(name = "source_system", nullable = false, length = 32)
  private BlueprintExternalAliasSource sourceSystem;

  /**
   * Blueprint product name as it appears in the external catalogue (the SCMDB export {@code
   * productName}).
   */
  @Column(name = "external_name", nullable = false, length = 255)
  private String externalName;

  /**
   * Product key this external name resolves to (matches {@link PersonalBlueprint#getProductKey()}).
   */
  @Column(name = "product_key", nullable = false, length = 255)
  private String productKey;

  /** Display spelling of the resolved product at the time the alias was created. */
  @Column(name = "product_name", nullable = false, length = 255)
  private String productName;

  /**
   * Optional link to the resolved produced item ({@code null} when the product is not present in
   * {@code game_item}). Audit aid only; the resolution dereferences {@link #productKey}.
   */
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "output_item_id")
  private GameItem outputItem;

  /** Whether this choice is personal or may resolve a name for every caller. */
  @Enumerated(EnumType.STRING)
  @Column(name = "review_status", nullable = false, length = 16)
  private BlueprintAliasReviewStatus reviewStatus = BlueprintAliasReviewStatus.PENDING;

  /** Free-form note explaining the alias provenance (e.g. who verified the in-game match). */
  @Column(columnDefinition = "TEXT")
  private String note;

  /** Submitting account, if recorded and still present. */
  @Column(name = "submitted_by")
  private UUID submittedBy;

  /** Owner of a personal choice, or the system provenance of a seeded global alias. */
  @Column(name = "created_by", length = 255)
  private String createdBy;
}
