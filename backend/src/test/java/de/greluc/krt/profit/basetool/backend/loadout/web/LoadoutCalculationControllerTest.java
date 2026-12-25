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

package de.greluc.krt.profit.basetool.backend.loadout.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutCalculationDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutCalculationRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutCalculationService;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** A calculation acts for the caller from the token (REQ-LCALC-007). */
@ExtendWith(MockitoExtension.class)
class LoadoutCalculationControllerTest {

  private static final UUID CALLER = UUID.fromString("7e5b0000-0000-4000-8000-0000000000d1");
  private static final UUID SHIP = UUID.fromString("7e5b0000-0000-4000-8000-0000000000d2");

  @Mock private LoadoutCalculationService calculations;

  @InjectMocks private LoadoutCalculationController controller;

  @Test
  void aCalculation_isForTheCallersShip() {
    LoadoutCalculationRequest request = new LoadoutCalculationRequest(List.of(), List.of());
    LoadoutCalculationDto answer =
        new LoadoutCalculationDto(SHIP, SHIP, null, 2, true, List.of(), List.of(), Set.of(), null);
    when(calculations.calculate(CALLER, SHIP, request)).thenReturn(answer);

    assertThat(controller.calculateLoadout(SHIP, request, CALLER)).isSameAs(answer);
  }
}
