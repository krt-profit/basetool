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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueLabels;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeMapLabel;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeTerminalLabel;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** The names a route shows, from the Flyway-built schema (REQ-TRADE-187, REQ-TRADE-189). */
@SpringBootTest
@Transactional
class StoredTradeLabelsIntegrationTest {

  private static final String SYSTEM = "Label-Test-System";

  @Autowired private TradeCatalogueLabels labels;
  @Autowired private TerminalRepository terminals;
  @Autowired private MaterialRepository materials;
  @Autowired private StarSystemRepository starSystems;
  @Autowired private StarmapObjectRepository objects;

  @Test
  @DisplayName("a terminal names its place, its body and its system; an unknown id is left out")
  void aTerminalNamesWhereItLies() {
    Terminal terminal = new Terminal();
    terminal.setIdTerminal(992_101);
    terminal.setName("Label-Test-Terminal");
    terminal.setOutpostName("Label-Test-Outpost");
    terminal.setSpaceStationName(" ");
    terminal.setMoonName("Label-Test-Moon");
    terminal.setPlanetName("Label-Test-Planet");
    terminal.setStarSystemName(SYSTEM);
    UUID id = terminals.saveAndFlush(terminal).getId();

    assertThat(labels.terminalLabels(Set.of(id, UUID.randomUUID())))
        .isEqualTo(
            Map.of(
                id,
                new TradeTerminalLabel(
                    "Label-Test-Terminal", "Label-Test-Outpost", "Label-Test-Moon", SYSTEM)));
  }

  @Test
  @DisplayName("a commodity reads with its name")
  void aCommodityReadsWithItsName() {
    Material commodity = new Material();
    commodity.setName("Label-Test-Ware");
    commodity.setType(MaterialType.REFINED);
    UUID id = materials.saveAndFlush(commodity).getId();

    assertThat(labels.commodityNames(Set.of(id, UUID.randomUUID())))
        .isEqualTo(Map.of(id, "Label-Test-Ware"));
  }

  @Test
  @DisplayName("an object an admin hid is left out, a visible one reads with both names")
  void onlyVisibleObjectsAreNamed() {
    StarSystem system = new StarSystem();
    system.setIdSystem(992_102);
    system.setName(SYSTEM);
    system.setIsAvailableLive(true);
    starSystems.saveAndFlush(system);
    UUID shown = object("Shown", null);
    UUID hidden = object("Hidden", StarmapVisibilityOverride.HIDDEN);

    assertThat(labels.visibleMapObjects(Set.of(shown, hidden)))
        .isEqualTo(Map.of(shown, new TradeMapLabel("Shown", "Shown (de)")));
  }

  private UUID object(String name, @Nullable StarmapVisibilityOverride override) {
    StarmapObject object = new StarmapObject();
    object.setP4kUuid(UUID.randomUUID());
    object.setClassName("label_test_" + name);
    object.setName(name);
    object.setNameDe(name + " (de)");
    object.setStarSystem(SYSTEM);
    object.setPositionX(1.0);
    object.setPositionY(2.0);
    object.setPositionZ(3.0);
    object.setHideInStarmap(false);
    object.setVisibilityOverride(override);
    return objects.saveAndFlush(object).getId();
  }
}
