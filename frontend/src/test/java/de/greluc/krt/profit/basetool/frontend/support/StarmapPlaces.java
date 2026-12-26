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

package de.greluc.krt.profit.basetool.frontend.support;

import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MapTerminalFacts;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapObjectDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapResponse;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapSystemDto;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import lombok.experimental.UtilityClass;

/** Puts places on the starmap for the tests of the pages that link it (REQ-MAP-034). */
@UtilityClass
public class StarmapPlaces {

  /** What marks every map symbol. */
  public static final String SYMBOL = "data-testid=\"place-map\"";

  /**
   * Lets the starmap show places.
   *
   * @param backend the mocked backend
   * @param places their ids
   */
  public static void show(BackendApiClient backend, UUID... places) {
    show(backend, Arrays.stream(places).map(place -> place(place, List.of())).toList());
  }

  /**
   * Lets the starmap show a place with a terminal.
   *
   * @param backend the mocked backend
   * @param place the place
   * @param terminal the terminal that stands there
   */
  public static void showTerminal(BackendApiClient backend, UUID place, UUID terminal) {
    show(
        backend,
        List.of(
            place(place, List.of(new MapTerminalFacts(terminal, "Terminal", null, "COMMODITY")))));
  }

  /**
   * The address a symbol opens, as a page writes it.
   *
   * @param place the place
   * @param tab the tab it opens
   * @return the attribute
   */
  public static String link(UUID place, String tab) {
    return "href=\"/starmap?object=" + place + "&amp;tab=" + tab + "\"";
  }

  private static StarmapObjectDto place(UUID id, List<MapTerminalFacts> terminals) {
    return new StarmapObjectDto(
        id, "Place", null, null, List.of(), "STATION", null, null, null, null, null, false, null,
        true, List.of(), terminals, List.of(), 0, 0);
  }

  private static void show(BackendApiClient backend, List<StarmapObjectDto> objects) {
    when(backend.getCached(CachedCatalog.STARMAP, StarmapResponse.class))
        .thenReturn(
            new StarmapResponse(
                List.of(
                    new StarmapSystemDto(
                        UUID.randomUUID(), "Stanton", "decade", List.of(), objects)),
                List.of(),
                10));
  }
}
