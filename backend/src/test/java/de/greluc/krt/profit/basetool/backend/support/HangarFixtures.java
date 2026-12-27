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

package de.greluc.krt.profit.basetool.backend.support;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Saves the members, ship types and ships integration tests seed, through the repositories of the
 * test's application context.
 *
 * <p>A fixture with a tag starts every name it gives with that tag, so a test's rows stay apart
 * from the rows of the other tests sharing the database; one that records its rows hands each
 * committed member and ship type to {@link CommittedRows}, whose cleanup takes their ships with
 * them.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class HangarFixtures {

  /** Gives a seeded account rank 1 and marks it absent from Keycloak, as merge tests seed them. */
  public static final Consumer<User> RANKED_OUTSIDE_KEYCLOAK =
      user -> {
        user.setRank(1);
        user.setInKeycloak(false);
      };

  /** Makes a seeded ship a loaner, which carries neither a name nor an insurance. */
  public static final Consumer<Ship> LOANER =
      ship -> {
        ship.setOrigin(ShipOrigin.LOANER);
        ship.setName(null);
        ship.setInsurance(null);
      };

  /** The insurance a seeded ship carries unless the test sets its own. */
  private static final String INSURANCE = "LTI";

  /** The text a seeded ship's name starts with unless the test sets its own. */
  private static final String SHIP_NAME = "Private name ";

  /** The repository members are saved through. */
  private final UserRepository users;

  /** The repository the member role is read from. */
  private final RoleRepository roles;

  /** The repository ship types are saved and re-read through. */
  private final ShipTypeRepository shipTypes;

  /** The repository ships are saved through. */
  private final ShipRepository ships;

  /**
   * The tag every username and ship type name starts with, or {@code null} for names as given;
   * {@code withTag} returns a copy with another one.
   */
  @With @Nullable private final String tag;

  /**
   * The record each saved member and ship type is handed to, or {@code null} for a test that rolls
   * back; {@code withCommitted} returns a copy with another one.
   */
  @With @Nullable private final CommittedRows committed;

  /**
   * Builds a fixture over the test's repositories that gives names as they are and records nothing.
   *
   * @param context the test's application context
   * @return the fixture
   */
  public static @NotNull HangarFixtures of(@NotNull ApplicationContext context) {
    return new HangarFixtures(
        context.getBean(UserRepository.class),
        context.getBean(RoleRepository.class),
        context.getBean(ShipTypeRepository.class),
        context.getBean(ShipRepository.class),
        null,
        null);
  }

  /**
   * Saves an account without roles.
   *
   * @param name the part of the username that tells the test's accounts apart; the username is
   *     {@code <tag>-<name>-<random UUID>}, or {@code <name>-<random UUID>} without a tag
   * @return the saved account
   */
  public @NotNull User user(@NotNull String name) {
    return user(name, _ -> {});
  }

  /**
   * Saves an account without roles, after the test set its own details on it.
   *
   * @param name the part of the username that tells the test's accounts apart, as {@link
   *     #user(String)} builds it
   * @param details sets the test's own fields on the unsaved account
   * @return the saved account
   */
  public @NotNull User user(@NotNull String name, @NotNull Consumer<User> details) {
    User user = new User();
    UUID id = UUID.randomUUID();
    user.setId(committed == null ? id : committed.user(id));
    user.setUsername((tag == null ? "" : tag + "-") + name + "-" + UUID.randomUUID());
    details.accept(user);
    return users.saveAndFlush(user);
  }

  /**
   * Saves an account holding the KRT member role.
   *
   * @param name the part of the username that tells the test's accounts apart, as {@link
   *     #user(String)} builds it
   * @return the saved account
   */
  public @NotNull User member(@NotNull String name) {
    return user(name, user -> user.addRole(roles.findByCode(Roles.KRT_MEMBER).orElseThrow()));
  }

  /**
   * Saves a ship type.
   *
   * @param name the name, after the tag and a space when the fixture has one
   * @param withGuid whether the type carries a P4K GUID, which lists it in the game files
   * @return the saved ship type
   */
  public @NotNull ShipType shipType(@NotNull String name, boolean withGuid) {
    return shipType(name, withGuid, _ -> {});
  }

  /**
   * Saves a ship type after the test set its own details on it.
   *
   * @param name the name, after the tag and a space when the fixture has one
   * @param withGuid whether the type carries a P4K GUID, which lists it in the game files
   * @param details sets the test's own fields on the unsaved ship type
   * @return the saved ship type
   */
  public @NotNull ShipType shipType(
      @NotNull String name, boolean withGuid, @NotNull Consumer<ShipType> details) {
    ShipType type = new ShipType();
    type.setName(tag == null ? name : tag + " " + name);
    type.setP4kUuid(withGuid ? UUID.randomUUID() : null);
    details.accept(type);
    ShipType saved = shipTypes.saveAndFlush(type);
    if (committed != null) {
      committed.shipType(saved.getId());
    }
    return saved;
  }

  /**
   * Marks a saved ship type a concept ship through the guarded override write an administrator's
   * mark takes, which clears the persistence context.
   *
   * @param type the saved ship type, as last read
   * @return the ship type re-read with its concept-ship override
   */
  public @NotNull ShipType markConcept(@NotNull ShipType type) {
    shipTypes.changeConceptOverrideIfVersionMatches(
        type.getId(), ConceptOverride.CONCEPT_SHIP, type.getConceptOverrideVersion());
    return shipTypes.findById(type.getId()).orElseThrow();
  }

  /**
   * Marks a committed ship type a concept ship and lets it grant a loaner type by a pair override.
   *
   * @param jdbc the test's database
   * @param conceptShip the id of the ship type that grants
   * @param loanerType the id of the flight-ready type it grants
   */
  public static void grantLoaner(
      @NotNull JdbcTemplate jdbc, @NotNull UUID conceptShip, @NotNull UUID loanerType) {
    jdbc.update("UPDATE ship_type SET concept_override = 'CONCEPT_SHIP' WHERE id = ?", conceptShip);
    jdbc.update(
        "INSERT INTO loaner_pair_override (id, version, ship_type_id, loaner_type_id, setting)"
            + " VALUES (?, 0, ?, ?, 'GRANT')",
        UUID.randomUUID(),
        conceptShip,
        loanerType);
  }

  /**
   * Puts a seeded ship in an org unit's pool.
   *
   * @param unit the org unit that owns the ship
   * @return the detail {@link #ship(User, ShipType, Consumer)} applies
   */
  public static @NotNull Consumer<Ship> ownedBy(@NotNull OrgUnit unit) {
    return ship -> ship.setOwningOrgUnit(unit);
  }

  /**
   * Saves a pledged ship with lifetime insurance and a private name.
   *
   * @param owner the owner
   * @param type the ship type
   * @return the saved ship
   */
  public @NotNull Ship ship(@NotNull User owner, @NotNull ShipType type) {
    return ship(owner, type, _ -> {});
  }

  /**
   * Saves a pledged ship with lifetime insurance and a private name, after the test set its own
   * details on it.
   *
   * @param owner the owner
   * @param type the ship type
   * @param details sets the test's own fields on the unsaved ship, overriding the defaults
   * @return the saved ship
   */
  public @NotNull Ship ship(
      @NotNull User owner, @NotNull ShipType type, @NotNull Consumer<Ship> details) {
    Ship ship = new Ship();
    ship.setName(SHIP_NAME + UUID.randomUUID());
    ship.setShipType(type);
    ship.setInsurance(INSURANCE);
    ship.setOwner(owner);
    ship.setOrigin(ShipOrigin.PLEDGE);
    details.accept(ship);
    return ships.saveAndFlush(ship);
  }
}
