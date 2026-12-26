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

package de.greluc.krt.profit.basetool.frontend.kernel.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.kernel.model.LocationReferenceDto;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The location filter's view: only a chosen place outside the offer is unlisted. */
class LocationFilterViewTest {

  @Test
  void onlyAChosenPlaceOutsideTheOfferIsUnlisted() {
    UUID orison = UUID.randomUUID();
    List<LocationReferenceDto> offer = List.of(new LocationReferenceDto(orison, "Orison"));

    assertThat(new LocationFilterView(null, offer).selectedUnlisted()).isFalse();
    assertThat(new LocationFilterView(orison, offer).selectedUnlisted()).isFalse();
    assertThat(new LocationFilterView(UUID.randomUUID(), offer).selectedUnlisted()).isTrue();
    assertThat(new LocationFilterView(orison, List.of()).selectedUnlisted()).isTrue();
  }
}
