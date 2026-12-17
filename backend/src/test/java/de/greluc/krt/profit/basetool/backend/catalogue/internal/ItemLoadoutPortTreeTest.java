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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemLoadoutOccupantDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemLoadoutPortDto;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The item page shows an item's stored ports in game order, leaves out the ports no item can be
 * fitted to and names each port's occupant (REQ-P4K-101).
 */
class ItemLoadoutPortTreeTest {

  private static final UUID OWNER = UUID.randomUUID();

  /**
   * Builds one stored port.
   *
   * @param parent the parent port, or {@code null} for a top-level port
   * @param position the place among its siblings
   * @param name the port name
   * @param types the item types it takes
   * @param flags the port flags
   * @return the port
   */
  private static @NotNull GameItemLoadoutPort port(
      @Nullable GameItemLoadoutPort parent,
      int position,
      @NotNull String name,
      @NotNull List<String> types,
      @NotNull List<String> flags) {
    GameItemLoadoutPort port = new GameItemLoadoutPort();
    port.setId(UUID.randomUUID());
    port.setOwnerItemId(OWNER);
    port.setParentId(parent == null ? null : parent.getId());
    port.setPosition(position);
    port.setName(name);
    port.setTypes(types);
    port.setFlags(flags);
    port.setPortTags(List.of());
    port.setRequiredTags(List.of());
    return port;
  }

  @Test
  void siblingsFollowTheGameOrder_andHiddenOrTypelessPortsAreLeftOutWithTheirChildren() {
    GameItemLoadoutPort second = port(null, 1, "rack_02", List.of("Missile.Missile"), List.of());
    GameItemLoadoutPort first = port(null, 0, "rack_01", List.of("Missile.Missile"), List.of());
    GameItemLoadoutPort hidden =
        port(null, 2, "rack_hidden", List.of("Missile.Missile"), List.of("invisible"));
    GameItemLoadoutPort typeless = port(null, 3, "attach", List.of(), List.of());
    GameItemLoadoutPort underHidden = port(hidden, 0, "nested", List.of("Missile"), List.of());

    List<ItemLoadoutPortDto> shown =
        ItemLoadoutPortTree.of(List.of(second, hidden, underHidden, typeless, first), Map.of());

    assertThat(shown).extracting(ItemLoadoutPortDto::name).containsExactly("rack_01", "rack_02");
  }

  @Test
  void aPortCarriesItsFixedFlag_itsOccupantAndItsNestedPorts() {
    UUID missileItem = UUID.randomUUID();
    UUID missileGuid = UUID.randomUUID();
    UUID unknownGuid = UUID.randomUUID();
    GameItemLoadoutPort rack =
        port(null, 0, "rack", List.of("MissileLauncher.MissileRack"), List.of("uneditable"));
    rack.setItemGuid(missileGuid);
    rack.setGameItemId(missileItem);
    GameItemLoadoutPort nested = port(rack, 0, "nested", List.of("Missile.Missile"), List.of());
    nested.setItemGuid(unknownGuid);
    GameItemLoadoutPort empty = port(rack, 1, "empty", List.of("Missile.Missile"), List.of());

    ItemLoadoutPortDto shown =
        ItemLoadoutPortTree.of(List.of(rack, nested, empty), Map.of(missileItem, "Ignite II"))
            .getFirst();

    assertThat(shown.fixed()).isTrue();
    assertThat(shown.occupant())
        .isEqualTo(new ItemLoadoutOccupantDto(missileGuid, missileItem, "Ignite II"));
    assertThat(shown.ports())
        .extracting(ItemLoadoutPortDto::occupant)
        .containsExactly(new ItemLoadoutOccupantDto(unknownGuid, null, null), null);
    assertThat(shown.ports()).extracting(ItemLoadoutPortDto::fixed).containsExactly(false, false);
  }
}
