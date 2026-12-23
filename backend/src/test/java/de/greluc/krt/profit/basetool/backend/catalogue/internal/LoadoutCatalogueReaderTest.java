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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitReason;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemTags;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * Other modules read the port trees and item facts of loadouts in one snapshot and judge fits on it
 * (REQ-P4K-103).
 */
@SpringBootTest
@Transactional
class LoadoutCatalogueReaderTest {

  private static final String TAG = "LoadoutCatalogue " + UUID.randomUUID();
  private static final String GUN = "KrtReaderGun";

  @Autowired private LoadoutCatalogueReader reader;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private GameItemRepository items;
  @Autowired private GameItemTagsRepository tags;
  @Autowired private ShipTypeLoadoutPortRepository shipPorts;
  @Autowired private GameItemLoadoutPortRepository itemPorts;

  @Test
  void theSnapshot_holdsTheTreesAndFacts_andJudgesWithTheVehiclesTags() {
    GameItem factoryGun = item("Factory", null);
    GameItem gun = item("Own", new LoadoutItemTags(List.of("a"), List.of("Hull")));
    GameItem retired = item("Retired", null);
    retired.setP4kHiddenAt(Instant.now());
    GameItem rack = item("Rack", null);
    ShipType tagged = shipType("tagged", List.of("hull"));
    ShipType untagged = shipType("untagged", null);
    port(new ShipTypeLoadoutPort(), tagged.getId(), factoryGun.getId());
    port(new ShipTypeLoadoutPort(), untagged.getId(), null);
    GameItemLoadoutPort slot = new GameItemLoadoutPort();
    slot.setOwnerItemId(rack.getId());
    fill(slot, null);
    itemPorts.saveAndFlush(slot);

    LoadoutCatalogue catalogue =
        reader.read(
            List.of(tagged.getId(), untagged.getId()),
            List.of(gun.getId(), retired.getId(), rack.getId()));

    LoadoutPort nose = catalogue.shipPorts(tagged.getId()).getFirst();
    assertThat(nose.itemId()).isEqualTo(factoryGun.getId());
    assertThat(item(catalogue, factoryGun).tags()).isNull();
    assertThat(item(catalogue, gun).tags())
        .isEqualTo(new LoadoutItemTags(List.of("a"), List.of("Hull")));
    assertThat(item(catalogue, gun).selectable()).isTrue();
    assertThat(item(catalogue, retired).selectable()).isFalse();
    assertThat(catalogue.itemPorts(rack.getId()))
        .extracting(LoadoutPort::name)
        .containsExactly("nose");
    assertThat(catalogue.itemPorts(gun.getId())).isEmpty();
    assertThat(catalogue.judge(tagged.getId(), nose, item(catalogue, gun)).reasons()).isEmpty();
    assertThat(
            catalogue
                .judge(
                    untagged.getId(),
                    catalogue.shipPorts(untagged.getId()).getFirst(),
                    item(catalogue, gun))
                .reasons())
        .containsExactly(
            LoadoutFitReason.VEHICLE_TAGS_UNKNOWN, LoadoutFitReason.PORT_TAGS_INCOMPLETE);
    assertThat(catalogue.item(UUID.randomUUID())).isNull();
  }

  @Test
  void nothingAsked_readsNothing() {
    LoadoutCatalogue catalogue = reader.read(List.of(), List.of());

    assertThat(catalogue.shipPorts(UUID.randomUUID())).isEmpty();
  }

  private static @NotNull LoadoutItem item(
      @NotNull LoadoutCatalogue catalogue, @NotNull GameItem item) {
    return Objects.requireNonNull(catalogue.item(Objects.requireNonNull(item.getId())));
  }

  private @NotNull GameItem item(@NotNull String name, @Nullable LoadoutItemTags itemTags) {
    GameItem item = new GameItem();
    item.setName(TAG + " " + name);
    item.setP4kType(GUN);
    item.setP4kSubType("Gun");
    item.setP4kSize(1);
    GameItem saved = items.saveAndFlush(item);
    if (itemTags != null) {
      tags.saveAndFlush(
          new GameItemTags(saved.getId(), itemTags.tags(), itemTags.requiredTags(), null));
    }
    return saved;
  }

  private @NotNull ShipType shipType(@NotNull String name, @Nullable List<String> portTags) {
    ShipType type = new ShipType();
    type.setName(TAG + " " + name);
    type.setItemPortTags(portTags);
    type.setRequiredItemTags(portTags == null ? null : List.of());
    return shipTypes.saveAndFlush(type);
  }

  private void port(
      @NotNull ShipTypeLoadoutPort port, @NotNull UUID shipTypeId, @Nullable UUID occupant) {
    port.setShipTypeId(shipTypeId);
    fill(port, occupant);
    shipPorts.saveAndFlush(port);
  }

  private static void fill(@NotNull LoadoutPortColumns port, @Nullable UUID occupant) {
    port.setId(UUID.randomUUID());
    port.setName("nose");
    port.setTypes(List.of(GUN));
    port.setFlags(List.of());
    port.setPortTags(List.of());
    port.setRequiredTags(List.of());
    port.setGameItemId(occupant);
  }
}
