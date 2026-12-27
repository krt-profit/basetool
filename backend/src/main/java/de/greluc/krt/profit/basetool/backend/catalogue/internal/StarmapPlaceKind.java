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

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;
import java.util.Locale;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The nine UEX location tables that link to the starmap tree (REQ-P4K-035, ADR-0345), in linking
 * order, parents first; a planet comes before the orbit that takes its link. Each names the starmap
 * types it can link to, as type families (the type's lower-case name up to its first {@code _}, so
 * {@code Outpost_InvalidQT} is {@code outpost}) taken from the LIVE catalogue's types, and the
 * denormalised parent-name columns the UEX feed gives it, nearest parent first.
 */
@RequiredArgsConstructor
@Getter
public enum StarmapPlaceKind {

  /** {@code star_system}: the system's star, which carries its name ({@code Stanton}). */
  STAR_SYSTEM(
      "star_system",
      "id_system",
      false,
      ImmutableSet.of("star", "solarsystem"),
      ImmutableList.of()),

  /** {@code planet}. */
  PLANET("planet", "id_planet", false, ImmutableSet.of("planet"), ImmutableList.of()),

  /**
   * {@code orbit}: a planet's orbit, which shares its UEX id with the planet and takes its link, or
   * a jump point ({@code JumpPoint}, {@code Anomaly} in Pyro and Nyx), a Lagrange point, a belt or
   * a star, which links nothing; the families serve the review's proposals.
   */
  ORBIT(
      "orbit",
      "id_orbit",
      false,
      ImmutableSet.of("planet", "jumppoint", "anomaly"),
      ImmutableList.of()),

  /** {@code moon}. */
  MOON(
      "moon",
      "id_moon",
      false,
      ImmutableSet.of("moon"),
      ImmutableList.of(Parent.PLANET, Parent.ORBIT)),

  /** {@code city}: a {@code LandingZone}, or a {@code Manmade} city such as Levski. */
  CITY(
      "city",
      "id_city",
      false,
      ImmutableSet.of("landingzone", "manmade"),
      ImmutableList.of(Parent.MOON, Parent.PLANET, Parent.ORBIT)),

  /** {@code space_station}: {@code Manmade} and {@code Manmade_VisibleOnInteraction} stations. */
  SPACE_STATION(
      "space_station",
      "id_space_station",
      true,
      ImmutableSet.of("manmade", "landingzone"),
      ImmutableList.of(Parent.MOON, Parent.PLANET, Parent.ORBIT)),

  /** {@code outpost}. */
  OUTPOST(
      "outpost",
      "id_outpost",
      true,
      ImmutableSet.of("outpost", "manmade"),
      ImmutableList.of(Parent.MOON, Parent.PLANET, Parent.ORBIT)),

  /** {@code poi}. */
  POI(
      "poi",
      "id_poi",
      true,
      ImmutableSet.of("pointofinterest", "outpost", "manmade", "asteroid", "navpoint", "anomaly"),
      ImmutableList.of(
          Parent.CITY,
          Parent.SPACE_STATION,
          Parent.OUTPOST,
          Parent.MOON,
          Parent.PLANET,
          Parent.ORBIT)),

  /** {@code terminal}: never a starmap object; its place is its nearest linked parent. */
  TERMINAL(
      "terminal",
      "id_terminal",
      true,
      ImmutableSet.of("manmade", "pointofinterest", "outpost", "landingzone"),
      ImmutableList.of(
          Parent.CITY,
          Parent.SPACE_STATION,
          Parent.OUTPOST,
          Parent.MOON,
          Parent.PLANET,
          Parent.ORBIT));

  /** The {@code NULL} literal a table without a column selects in its place. */
  private static final String NO_TEXT = "CAST(NULL AS TEXT)";

  /** The table. */
  @NotNull private final String table;

  /** The column of the row's UEX id. */
  @NotNull private final String uexIdColumn;

  /** Whether the table keeps UEX's {@code nickname}. */
  private final boolean nicknamed;

  /** The type families of the starmap objects a row can link to. */
  @NotNull @Unmodifiable private final ImmutableSet<String> typeFamilies;

  /**
   * The parents below the star system a row may name, nearest first; the star system closes every
   * chain.
   */
  @NotNull @Unmodifiable private final ImmutableList<Parent> parents;

  /**
   * Returns the family of a starmap type: its lower-case name up to its first {@code _}.
   *
   * @param type the object's type, or {@code null}
   * @return the family, or {@code null} for a missing or blank type
   */
  @Contract(pure = true)
  @Nullable
  static String typeFamily(@Nullable String type) {
    if (type == null || type.isBlank()) {
      return null;
    }
    String family = type.strip().toLowerCase(Locale.ROOT);
    int cut = family.indexOf('_');
    return cut < 0 ? family : family.substring(0, cut);
  }

  /**
   * Whether a row of this table is a place on or at a body instead of a body, orbit or system.
   *
   * @return {@code true} for a city, station, outpost, point of interest and terminal
   */
  boolean isPlace() {
    return switch (this) {
      case CITY, SPACE_STATION, OUTPOST, POI, TERMINAL -> true;
      case STAR_SYSTEM, PLANET, ORBIT, MOON -> false;
    };
  }

  /**
   * Whether a starmap type belongs to one of this kind's families.
   *
   * @param type the object's type, or {@code null}
   * @return {@code true} when its family is one of this kind's
   */
  public boolean accepts(@Nullable String type) {
    String family = typeFamily(type);
    return family != null && typeFamilies.contains(family);
  }

  /**
   * Whether a storage place references rows of this table (REQ-P4K-036).
   *
   * @return {@code true} for the cities and the space stations
   */
  public boolean isOnStoragePlaces() {
    return this == CITY || this == SPACE_STATION;
  }

  /**
   * The native query that reads every row of the table as a {@link StarmapPlaceRow}: id, UEX id,
   * name, nickname, the star system, planet, orbit, moon, city, space station and outpost names,
   * the live flag, the terminal type, the link, its manual flag and whether the last complete UEX
   * feed contained the row.
   *
   * @return the query text
   */
  @NotNull
  String rowsQuery() {
    String system = this == STAR_SYSTEM ? "name" : "star_system_name";
    return "SELECT id, "
        + uexIdColumn
        + ", name, "
        + (nicknamed ? "nickname" : NO_TEXT)
        + ", "
        + system
        + ", "
        + column(Parent.PLANET)
        + ", "
        + column(Parent.ORBIT)
        + ", "
        + column(Parent.MOON)
        + ", "
        + column(Parent.CITY)
        + ", "
        + column(Parent.SPACE_STATION)
        + ", "
        + column(Parent.OUTPOST)
        + ", is_available_live, "
        + (this == TERMINAL ? "type" : NO_TEXT)
        + ", starmap_object_id, starmap_link_manual, "
        + (isOnStoragePlaces() ? "uex_reported" : "TRUE")
        + " FROM "
        + table;
  }

  /**
   * The native statement that notes which rows of a table a complete UEX feed contained; it writes
   * only the rows whose note changes. Only the tables {@link #isOnStoragePlaces} names keep it.
   *
   * @return the statement with the parameter {@code uexIds}, an {@code int[]} literal of the feed's
   *     ids
   */
  @NotNull
  String reportedStatement() {
    return "UPDATE "
        + table
        + " SET uex_reported = NOT uex_reported WHERE uex_reported <> COALESCE("
        + uexIdColumn
        + " = ANY(CAST(:uexIds AS INT[])), FALSE)";
  }

  /**
   * The native statement an APPLY links rows with, all of a table at once; it leaves a manual link
   * alone.
   *
   * @return the statement with the parameters {@code ids} and {@code objectIds}, two {@code uuid[]}
   *     literals of the same length, a {@code NULL} object unlinking its row
   */
  @NotNull
  String autoLinkStatement() {
    return "UPDATE "
        + table
        + " t SET starmap_object_id = v.object_id"
        + " FROM unnest(CAST(:ids AS UUID[]), CAST(:objectIds AS UUID[])) AS v(id, object_id)"
        + " WHERE t.id = v.id AND t.starmap_link_manual = FALSE";
  }

  /**
   * The native statement an admin sets or clears a link with, compare-and-set on the link the admin
   * saw.
   *
   * @return the statement with the parameters {@code objectId}, {@code manual}, {@code id}, {@code
   *     expectedObjectId} and {@code expectedManual}
   */
  @NotNull
  String manualLinkStatement() {
    return "UPDATE "
        + table
        + " SET starmap_object_id = CAST(:objectId AS UUID), starmap_link_manual = :manual"
        + " WHERE id = :id AND starmap_link_manual = :expectedManual"
        + " AND starmap_object_id IS NOT DISTINCT FROM CAST(:expectedObjectId AS UUID)";
  }

  /**
   * The column of a parent name in this table, or a {@code NULL} literal when it has none.
   *
   * @param parent the parent
   * @return the column or the literal
   */
  @NotNull
  private String column(@NotNull Parent parent) {
    return parents.contains(parent) ? parent.getColumn() : NO_TEXT;
  }

  /** A parent a UEX row names by a denormalised column. */
  @RequiredArgsConstructor
  @Getter
  public enum Parent {

    /** The planet, {@code planet_name}. */
    PLANET("planet_name"),

    /** The orbit, {@code orbit_name}. */
    ORBIT("orbit_name"),

    /** The moon, {@code moon_name}. */
    MOON("moon_name"),

    /** The city, {@code city_name}. */
    CITY("city_name"),

    /** The space station, {@code space_station_name}. */
    SPACE_STATION("space_station_name"),

    /** The outpost, {@code outpost_name}. */
    OUTPOST("outpost_name");

    /** The column naming the parent. */
    @NotNull private final String column;

    /**
     * Returns the place kind of the parent.
     *
     * @return the kind
     */
    @NotNull
    public StarmapPlaceKind kind() {
      return switch (this) {
        case PLANET -> StarmapPlaceKind.PLANET;
        case ORBIT -> StarmapPlaceKind.ORBIT;
        case MOON -> StarmapPlaceKind.MOON;
        case CITY -> StarmapPlaceKind.CITY;
        case SPACE_STATION -> StarmapPlaceKind.SPACE_STATION;
        case OUTPOST -> StarmapPlaceKind.OUTPOST;
      };
    }
  }
}
