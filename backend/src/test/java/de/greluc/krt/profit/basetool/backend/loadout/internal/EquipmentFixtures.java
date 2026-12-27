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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoPurpose;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Seeds a ship type whose port tree holds every kind of slot the loadout rules tell apart, and the
 * parts that go into it.
 *
 * <p>The nose turret holds {@link #turret} with {@link #gun} below it; {@link #otherTurret} brings
 * the ports {@code left} and {@code right} instead of {@code gun}. {@code Wing} and {@code wing}
 * share a path, {@code cooler} is fixed, {@code tail} is hidden, {@code seat}, {@code display} and
 * {@code battery} are no equipment.
 */
final class EquipmentFixtures {

  static final String NOSE = "nose";
  static final String NOSE_GUN = "nose/gun";
  static final String SHIELD = "shield";

  private final JdbcTemplate jdbc;
  private final GameItemRepository items;
  private final String tag = "Eq" + UUID.randomUUID().toString().substring(0, 8) + " ";
  private final List<UUID> stored = new ArrayList<>();

  final ShipType type;
  final UUID turret;
  final UUID gun;
  final UUID shield;
  final UUID cooler;
  final UUID otherTurret;
  final UUID otherGun;
  final UUID bigGun;
  final UUID otherShield;
  final UUID paint;
  final UUID foreignPaint;

  /**
   * Seeds the ship type and the parts.
   *
   * @param context the test's application context
   * @param hangar the hangar fixtures that name and clean up the ship type
   */
  EquipmentFixtures(@NotNull ApplicationContext context, @NotNull HangarFixtures hangar) {
    jdbc = context.getBean(JdbcTemplate.class);
    items = context.getBean(GameItemRepository.class);
    type = hangar.shipType("Gladius", true);
    jdbc.update(
        "UPDATE ship_type SET item_port_tags = '{}', required_item_tags = '{}' WHERE id = ?",
        type.getId());
    turret = item("Turret", "Turret", 3);
    gun = item("Gun", "WeaponGun", 2);
    shield = item("Shield", "Shield", 1);
    cooler = item("Cooler", "Cooler", 1);
    otherTurret = item("Other turret", "Turret", 3);
    otherGun = item("Other gun", "WeaponGun", 2);
    bigGun = item("Big gun", "WeaponGun", 5);
    otherShield = item("Other shield", "Shield", 1);
    paint = item("Paint", "Paints", 1);
    foreignPaint = item("Foreign paint", "Paints", 1);
    UUID nose = shipPort(null, NOSE, "Turret", 3, turret);
    shipPort(nose, "gun", "WeaponGun", 2, gun);
    shipPort(null, SHIELD, "Shield", 1, shield);
    flagged(shipPort(null, "cooler", "Cooler", 1, cooler), "uneditable");
    flagged(shipPort(null, "tail", "WeaponGun", 2, null), "invisible");
    shipPort(null, "wing", "WeaponGun", 2, null);
    shipPort(null, "Wing", "WeaponGun", 2, gun);
    shipPort(null, "seat", "Seat", 1, null);
    shipPort(null, "display", "Display", 1, null);
    shipPort(null, "battery", "Battery", 1, null);
    shipPort(null, "paint", "Paints", 1, null);
    itemPort(turret, "gun", 2);
    itemPort(otherTurret, "left", 2);
    itemPort(otherTurret, "right", 2);
    jdbc.update(
        "INSERT INTO ship_type_paint (game_item_id, ship_type_id) VALUES (?, ?)",
        paint,
        type.getId());
  }

  /**
   * Builds the entry of a slot whose acquisition nobody stated.
   *
   * @param slot the slot
   * @param item the part, or {@code null} to empty the slot
   * @return the entry a save sends
   */
  static @NotNull SlotEntryRequest entry(@NotNull String slot, @Nullable UUID item) {
    return new SlotEntryRequest(slot, item, null, null, null);
  }

  /**
   * Builds what a read returns for {@link #entry}.
   *
   * @param slot the slot
   * @param item the part, or {@code null} for an emptied slot
   * @return the entry a read returns
   */
  static @NotNull SlotEntryDto stored(@NotNull String slot, @Nullable UUID item) {
    return new SlotEntryDto(slot, item, item == null ? null : Acquisition.UNKNOWN, null, List.of());
  }

  /**
   * Stores an item the catalogue offers.
   *
   * @param name its name after the fixture's tag
   * @param type its type in the game files
   * @param size its size
   * @return its id
   */
  @NotNull
  UUID item(@NotNull String name, @NotNull String type, int size) {
    GameItem item = new GameItem();
    item.setName(tag + name);
    item.setP4kType(type);
    item.setP4kSize(size);
    UUID id = items.saveAndFlush(item).getId();
    stored.add(id);
    jdbc.update(
        "INSERT INTO game_item_tags (game_item_id, tags, required_tags) VALUES (?, '{}', '{}')",
        id);
    return id;
  }

  /**
   * Records every item stored so far for removal, for a test that commits its rows.
   *
   * @param committed the rows the test removes afterwards
   */
  void recordIn(@NotNull CommittedRows committed) {
    stored.forEach(committed::gameItem);
  }

  /**
   * Turns two items into the UEX row and the Wiki row of one item, which a sync merges.
   *
   * @param uexRow the item that goes
   * @param wikiRow the item that stays
   * @return the name both carry
   */
  @NotNull
  String twins(@NotNull UUID uexRow, @NotNull UUID wikiRow) {
    String name = tag + "Twin " + uexRow;
    jdbc.update(
        "UPDATE game_item SET name = ?, uex_name = ?, kind = 'GENERIC', external_uuid = NULL,"
            + " uex_item_id = ?, source_systems = 'UEX_ONLY' WHERE id = ?",
        name,
        name,
        Math.floorMod(uexRow.hashCode(), 1_000_000_000) + 100_000,
        uexRow);
    jdbc.update(
        "UPDATE game_item SET name = ?, kind = 'GENERIC', external_uuid = ?, uex_item_id = NULL,"
            + " source_systems = 'WIKI_ONLY' WHERE id = ?",
        name,
        UUID.randomUUID(),
        wikiRow);
    return name;
  }

  /**
   * Stores a turret that takes guns.
   *
   * @param name its name after the fixture's tag
   * @param gunSize the size of its ports
   * @param ports the names of its ports
   * @return its id
   */
  @NotNull
  UUID turretWith(@NotNull String name, int gunSize, @NotNull String... ports) {
    UUID id = item(name, "Turret", 3);
    for (String port : ports) {
      itemPort(id, port, gunSize);
    }
    return id;
  }

  /**
   * Changes the size a port of an item takes, as an import does.
   *
   * @param owner the item
   * @param name the port's name
   * @param size the size it takes
   */
  void resizeItemPort(@NotNull UUID owner, @NotNull String name, int size) {
    jdbc.update(
        "UPDATE game_item_loadout_port SET min_size = ?, max_size = ?"
            + " WHERE owner_item_id = ? AND name = ?",
        size,
        size,
        owner,
        name);
  }

  /**
   * Stores a point-defence turret.
   *
   * @param name its name after the fixture's tag
   * @param size its size
   * @return its id
   */
  @NotNull
  UUID pointDefence(@NotNull String name, int size) {
    UUID id = item(name, "Turret", size);
    jdbc.update("UPDATE game_item SET p4k_sub_type = 'PDCTurret' WHERE id = ?", id);
    return id;
  }

  /**
   * Retires an item, as an admin's hide does.
   *
   * @param item the item
   */
  void retire(@NotNull UUID item) {
    jdbc.update("UPDATE game_item SET p4k_hidden_at = now() WHERE id = ?", item);
  }

  /**
   * Offers a retired item again.
   *
   * @param item the item
   */
  void offerAgain(@NotNull UUID item) {
    jdbc.update("UPDATE game_item SET p4k_hidden_at = NULL WHERE id = ?", item);
  }

  /**
   * Adds a port to the ship type.
   *
   * @param parent the port above, or {@code null}
   * @param name its name
   * @param type the item type it takes
   * @param size the size it takes
   * @param part its factory part, or {@code null}
   * @return its id
   */
  @NotNull
  UUID shipPort(
      @Nullable UUID parent,
      @NotNull String name,
      @NotNull String type,
      int size,
      @Nullable UUID part) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO ship_type_loadout_port (id, ship_type_id, parent_id, position, name, min_size,
          max_size, types, flags, port_tags, required_tags, item_guid, game_item_id)
        VALUES (?, ?, ?, (SELECT count(*) FROM ship_type_loadout_port WHERE ship_type_id = ?), ?,
          ?, ?, ARRAY[?], '{}', '{}', '{}', ?, ?)
        """,
        id,
        this.type.getId(),
        parent,
        this.type.getId(),
        name,
        size,
        size,
        type,
        part == null ? null : UUID.randomUUID(),
        part);
    return id;
  }

  /**
   * States what the ship uses the factory cargo grid of a port for.
   *
   * @param port the port of the ship type
   * @param purpose the use
   */
  void cargoPurpose(@NotNull UUID port, @NotNull CargoPurpose purpose) {
    jdbc.update(
        "UPDATE ship_type_loadout_port SET cargo_purpose = ? WHERE id = ?", purpose.name(), port);
  }

  /**
   * Removes a port of the ship type with everything below it, as an import does.
   *
   * @param name the port's name
   */
  void dropPort(@NotNull String name) {
    jdbc.update(
        "DELETE FROM ship_type_loadout_port WHERE ship_type_id = ? AND name = ?",
        type.getId(),
        name);
  }

  /**
   * Changes the size a port takes and its factory part, as an import does.
   *
   * @param name the port's name
   * @param size the size it takes
   * @param part its factory part
   */
  void changePort(@NotNull String name, int size, @NotNull UUID part) {
    jdbc.update(
        "UPDATE ship_type_loadout_port SET min_size = ?, max_size = ?, item_guid = ?,"
            + " game_item_id = ? WHERE ship_type_id = ? AND name = ?",
        size,
        size,
        UUID.randomUUID(),
        part,
        type.getId(),
        name);
  }

  /**
   * Records an applied P4K import of a Build.
   *
   * @param build the Build's version
   */
  void importBuild(@NotNull String build) {
    Timestamp later = Timestamp.from(Instant.now().plusSeconds(3600));
    jdbc.update(
        """
        INSERT INTO p4k_import_run (id, channel, build_branch, build_version, change_number,
          build_id, created_by, applied_at)
        VALUES (?, 'LIVE', 'branch', ?, 1, 'id', ?,
          GREATEST(?, (SELECT max(applied_at) + interval '1 second' FROM p4k_import_run)))
        """,
        UUID.randomUUID(),
        build,
        UUID.randomUUID(),
        later);
  }

  private void itemPort(@NotNull UUID owner, @NotNull String name, int size) {
    itemPort(owner, name, "WeaponGun", size, null);
  }

  /**
   * Stores a module whose port tree the catalogue states and that carries no cargo grid.
   *
   * @param name its name after the fixture's tag
   * @return its id
   */
  @NotNull
  UUID moduleWithoutGrid(@NotNull String name) {
    UUID id = item(name, "Module", 1);
    itemPort(id, "rack", 1);
    return id;
  }

  /**
   * Adds a port to an item that holds a part of its own.
   *
   * @param owner the item
   * @param name the port's name
   * @param type the item type it takes
   * @param part its factory part, of size 1
   */
  void itemPortHolding(
      @NotNull UUID owner, @NotNull String name, @NotNull String type, @NotNull UUID part) {
    itemPort(owner, name, type, 1, part);
  }

  private void itemPort(
      @NotNull UUID owner,
      @NotNull String name,
      @NotNull String type,
      int size,
      @Nullable UUID part) {
    jdbc.update(
        """
        INSERT INTO game_item_loadout_port (id, owner_item_id, position, name, min_size, max_size,
          types, flags, port_tags, required_tags, game_item_id)
        VALUES (?, ?, 0, ?, ?, ?, ARRAY[?], '{}', '{}', '{}', ?)
        """,
        UUID.randomUUID(),
        owner,
        name,
        size,
        size,
        type,
        part);
  }

  /**
   * Adds a port to the ship type whose factory part is no item, as the import stores it.
   *
   * @param name the port's name
   * @param types the item types it takes
   * @param partType the type and the subtype of the part, or {@code null} for a part the export
   *     mounts without defining it
   * @param values the part's values as JSON
   * @return the port's id
   */
  UUID factoryPart(
      @NotNull String name,
      @NotNull List<String> types,
      @Nullable String partType,
      @NotNull String values) {
    UUID part = UUID.randomUUID();
    String[] type = partType == null ? new String[2] : partType.split("\\.", 2);
    jdbc.update(
        """
        INSERT INTO loadout_factory_part (item_guid, defined, p4k_type, p4k_sub_type, p4k_size,
          part_values, p4k_value_origin)
        VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), 'UNENCRYPTED')
        """,
        part,
        partType != null,
        type[0],
        type.length > 1 ? type[1] : null,
        partType == null ? null : 1,
        values);
    UUID port = shipPort(null, name, types.getFirst(), 1, null);
    jdbc.update(
        "UPDATE ship_type_loadout_port SET item_guid = ?, types = string_to_array(?, ',')"
            + " WHERE id = ?",
        part,
        String.join(",", types),
        port);
    return port;
  }

  /**
   * Marks a port whose factory part the export names without a GUID.
   *
   * @param port the port of the ship type
   */
  void unresolvedPart(@NotNull UUID port) {
    jdbc.update("UPDATE ship_type_loadout_port SET item_unresolved = TRUE WHERE id = ?", port);
  }

  /**
   * Puts a factory part on a port that the catalogue does not hold as an item.
   *
   * @param port the port of the ship type
   */
  void unknownPart(@NotNull UUID port) {
    jdbc.update(
        "UPDATE ship_type_loadout_port SET item_guid = ? WHERE id = ?", UUID.randomUUID(), port);
  }

  private void flagged(@NotNull UUID port, @NotNull String flag) {
    jdbc.update("UPDATE ship_type_loadout_port SET flags = ARRAY[?] WHERE id = ?", flag, port);
  }
}
