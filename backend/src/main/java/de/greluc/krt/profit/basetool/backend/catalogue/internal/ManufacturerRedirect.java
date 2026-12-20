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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Keeps the id of a merged manufacturer as an alias of the manufacturer that stays (REQ-CATX-008).
 * Rows are written by {@link ManufacturerRedirectRepository#alias}; the entity serves the queries.
 */
@Entity
@Table(name = "manufacturer_redirect")
@Getter
@NoArgsConstructor
public class ManufacturerRedirect extends AbstractEntity<UUID> {

  /** The merged manufacturer's id. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  private UUID id;

  /** The manufacturer that stays; an alias always points at a live manufacturer. */
  @ManyToOne(optional = false, fetch = FetchType.LAZY)
  @JoinColumn(name = "canonical_id", nullable = false)
  private Manufacturer canonicalManufacturer;
}
