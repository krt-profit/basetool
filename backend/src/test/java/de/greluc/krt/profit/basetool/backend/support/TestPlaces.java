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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Gives a test location the starmap object every {@code location} row shares its id with
 * (REQ-P4K-115): one of its own, without a city or a space station, so no UEX reference and no
 * refinery come with it.
 */
public final class TestPlaces {

  /** Non-instantiable holder of static helpers. */
  private TestPlaces() {}

  /**
   * Inserts a starmap object for a location and gives the location its id.
   *
   * @param location the unsaved location
   * @param jdbc the test's JDBC template
   * @return the same location
   */
  @NotNull
  public static Location onOwnObject(@NotNull Location location, @NotNull JdbcTemplate jdbc) {
    location.setId(visibleNode(jdbc));
    return location;
  }

  /**
   * Inserts a visible location on a starmap object of its own, for a test that writes its rows with
   * SQL.
   *
   * @param jdbc the test's JDBC template
   * @param id the location's id
   * @param name the location's name
   * @return the location's id
   */
  @NotNull
  public static UUID insertLocation(
      @NotNull JdbcTemplate jdbc, @NotNull UUID id, @NotNull String name) {
    insertNode(jdbc, id);
    jdbc.update(
        "INSERT INTO location (id, version, name, hidden) VALUES (?, 0, ?, false)", id, name);
    return id;
  }

  /**
   * Gives a location a city of its own without a UEX id, for a test that needs a refinery or a UEX
   * reference there.
   *
   * @param jdbc the test's JDBC template
   * @param id the location's id
   * @return the city's id
   */
  @NotNull
  public static UUID linkOwnCity(@NotNull JdbcTemplate jdbc, @NotNull UUID id) {
    UUID city = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO city (id, version, created_at, updated_at, name) VALUES (?, 0, now(), now(),"
            + " ?)",
        city,
        "Test city " + city);
    jdbc.update("UPDATE location SET city_id = ? WHERE id = ?", city, id);
    return city;
  }

  /**
   * Inserts a curated home location on a starmap object of its own, for a test whose patch change
   * asks for a home location, which needs one on offer (REQ-PATCH-062).
   *
   * @param jdbc the test's JDBC template
   * @param name the location's name
   * @return the location's id
   */
  @NotNull
  public static UUID insertHomeLocation(@NotNull JdbcTemplate jdbc, @NotNull String name) {
    UUID id = insertLocation(jdbc, UUID.randomUUID(), name);
    jdbc.update("UPDATE location SET is_home_location = TRUE WHERE id = ?", id);
    return id;
  }

  /**
   * Deletes a location with its starmap object and its city; does nothing when it is gone already.
   *
   * @param jdbc the test's JDBC template
   * @param id the location's id
   */
  public static void deleteLocation(@NotNull JdbcTemplate jdbc, @NotNull UUID id) {
    jdbc.queryForList("DELETE FROM location WHERE id = ? RETURNING city_id", UUID.class, id)
        .forEach(city -> jdbc.update("DELETE FROM city WHERE id = ?", city));
    jdbc.update("DELETE FROM starmap_object WHERE id = ?", id);
  }

  /**
   * Inserts a starmap object an admin set visible, for a test that creates a storage place on it
   * (REQ-P4K-036, REQ-P4K-038).
   *
   * @param jdbc the test's JDBC template
   * @return the object's id, which its storage place takes
   */
  @NotNull
  public static UUID visibleNode(@NotNull JdbcTemplate jdbc) {
    UUID id = UUID.randomUUID();
    insertNode(jdbc, id);
    return id;
  }

  /**
   * Reads the P4K GUID of a starmap object.
   *
   * @param jdbc the test's JDBC template
   * @param id the object's id
   * @return its GUID
   */
  @NotNull
  public static UUID guidOf(@NotNull JdbcTemplate jdbc, @NotNull UUID id) {
    return Objects.requireNonNull(
        jdbc.queryForObject("SELECT p4k_uuid FROM starmap_object WHERE id = ?", UUID.class, id));
  }

  private static void insertNode(@NotNull JdbcTemplate jdbc, @NotNull UUID id) {
    jdbc.update(
        "INSERT INTO starmap_object (id, p4k_uuid, class_name, visibility_override, version)"
            + " VALUES (?, ?, ?, 'VISIBLE', 0)",
        id,
        UUID.randomUUID(),
        "Test_Node_" + id);
  }
}
