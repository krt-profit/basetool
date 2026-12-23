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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueApplied;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueApplyObserver;
import jakarta.persistence.EntityManager;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Calls the modules that compare the catalogue before and after an applied import. */
@Component
@RequiredArgsConstructor
class P4kApplyObservers {

  private final List<CatalogueApplyObserver> observers;
  private final EntityManager entityManager;

  /**
   * Lets every observer read the catalogue the import is about to replace.
   *
   * @return tells the observers that the import has written everything
   */
  @NotNull
  CatalogueApplied beforeApply() {
    List<CatalogueApplied> waiting =
        observers.stream().map(CatalogueApplyObserver::beforeApply).toList();
    return () -> {
      entityManager.flush();
      waiting.forEach(CatalogueApplied::applied);
    };
  }
}
