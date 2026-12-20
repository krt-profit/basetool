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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueManufacturerReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Reads every manufacturer row for the exchange catalogue snapshot (REQ-CATX-011). */
@Service
@RequiredArgsConstructor
class CatalogueManufacturerReaderService implements CatalogueManufacturerReader {

  private final ManufacturerRepository manufacturers;

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public List<Manufacturer> allManufacturers() {
    return manufacturers.findAll();
  }
}
