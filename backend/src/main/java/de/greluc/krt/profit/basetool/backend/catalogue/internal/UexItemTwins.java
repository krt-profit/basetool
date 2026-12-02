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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexItemDto;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides which game row a UEX-only row without a game UUID belongs to (REQ-DATA-044). Such a twin
 * belongs to the game row its listing's game UUID names when that row alone holds the UUID and
 * carries the listing's name; else, when no row holds the listing's UUID, to the single visible
 * game row carrying its name, or to the {@code _GS} row of two such rows. A game row holding a live
 * listing of its own keeps it; one holding none takes the twin's listing over, unless several twins
 * of the fetch name it. An unlisted twin, whose own listing left the fetch, merges by a name rule
 * only and hands no listing over.
 */
final class UexItemTwins {

  /** The candidate rows by id. */
  @NotNull private final Map<UUID, GameItem> rows = new HashMap<>();

  /** The ids of the rows holding a game UUID as P4K GUID or external UUID, by that UUID. */
  @NotNull private final Map<UUID, Set<UUID>> holders = new HashMap<>();

  /** The ids of the rows carrying a name as name or UEX name, by the folded name. */
  @NotNull private final Map<String, Set<UUID>> namesakes = new HashMap<>();

  /** The complete fetch's identity census, which tells whether a game row's own listing is live. */
  @NotNull private final UexIdentityCensus census;

  /**
   * Indexes the candidate rows.
   *
   * @param candidates the rows holding a listing's game UUID or carrying a listing's name
   * @param census the complete fetch's identity census
   */
  UexItemTwins(@NotNull Collection<GameItem> candidates, @NotNull UexIdentityCensus census) {
    this.census = census;
    for (GameItem row : candidates) {
      rows.put(row.getId(), row);
      for (UUID uuid : Arrays.asList(row.getP4kUuid(), row.getExternalUuid())) {
        if (uuid != null) {
          holders.computeIfAbsent(uuid, _ -> new LinkedHashSet<>()).add(row.getId());
        }
      }
      for (String name : Arrays.asList(row.getName(), row.getUexName())) {
        String key = UexIdentityCensus.nameKey(name);
        if (key != null) {
          namesakes.computeIfAbsent(key, _ -> new LinkedHashSet<>()).add(row.getId());
        }
      }
    }
  }

  /**
   * Tells whether a row may be a twin: only a UEX listing wrote it, and it holds a UEX item id but
   * neither a P4K GUID nor an external UUID.
   *
   * @param row the row
   * @return whether the twin rule considers it
   */
  static boolean isTwinCandidate(@NotNull GameItem row) {
    return row.getSourceSystems() == GameItemSourceSystem.UEX_ONLY
        && row.getUexItemId() != null
        && row.getExternalUuid() == null
        && row.getP4kUuid() == null;
  }

  /**
   * Tells whether a row is a game row: it holds a P4K GUID, or an external UUID on a row another
   * source than UEX wrote.
   *
   * @param row the row
   * @return whether a twin may merge into it
   */
  static boolean isGameRow(@NotNull GameItem row) {
    return row.getP4kUuid() != null
        || (row.getExternalUuid() != null
            && row.getSourceSystems() != GameItemSourceSystem.UEX_ONLY);
  }

  /**
   * Tells whether a row holds a UEX listing of its own that the complete fetch lists.
   *
   * @param row the row
   * @param census the complete fetch's identity census
   * @return {@code false} for a row holding no UEX item id or one the fetch no longer lists
   */
  static boolean holdsLiveListing(@NotNull GameItem row, @NotNull UexIdentityCensus census) {
    Integer own = row.getUexItemId();
    return own != null && census.containsId(own);
  }

  /**
   * Finds the game row of every twin. A game row without a live listing of its own takes over the
   * listing of the one twin naming it; when several twins name it, none of them merges.
   *
   * @param twins the UEX-only rows with their listings of the fetch
   * @return the merges
   */
  @NotNull
  List<Twin> findAll(@NotNull List<Listed> twins) {
    List<Twin> found = new ArrayList<>();
    Map<UUID, Integer> takeovers = new HashMap<>();
    for (Listed twin : twins) {
      Twin match = find(twin.row(), twin.listing());
      if (match != null) {
        found.add(match);
        if (takesOver(match)) {
          takeovers.merge(match.targetId(), 1, Integer::sum);
        }
      }
    }
    return found.stream()
        .filter(match -> !takesOver(match) || takeovers.getOrDefault(match.targetId(), 0) == 1)
        .toList();
  }

  /**
   * Finds the game row one twin belongs to, before {@link #findAll} weighs the takeovers against
   * each other.
   *
   * @param twin the UEX-only row
   * @param listing the twin's listing of the fetch
   * @return the merge, or {@code null} when no rule finds a single game row
   */
  @Nullable
  Twin find(@NotNull GameItem twin, @NotNull UexItemDto listing) {
    String name = UexIdentityCensus.nameKey(listing.name());
    if (!isTwinCandidate(twin) || name == null) {
      return null;
    }
    UUID uuid = UexValues.parseUuid(listing.uuid());
    Set<UUID> holding = uuid == null ? Set.of() : holders.getOrDefault(uuid, Set.of());
    if (!holding.isEmpty()) {
      GameItem holder = holding.size() == 1 ? rows.get(holding.iterator().next()) : null;
      return holder != null && isGameRow(holder) && carries(holder, name)
          ? new Twin(twin.getId(), holder.getId(), UexItemTwinRule.GAME_UUID)
          : null;
    }
    return byName(twin, name);
  }

  /**
   * Finds the game row of every unlisted twin, a UEX-only row whose own UEX item id the complete
   * fetch no longer lists. Without a listing there is no game UUID, so only the name rules apply,
   * by the row's {@linkplain #unlistedName UEX name}; such a twin hands no listing over, so the
   * game row keeps its own, live or not.
   *
   * @param twins the UEX-only rows the fetch holds no listing for
   * @return the merges
   */
  @NotNull
  List<Twin> findAllUnlisted(@NotNull Collection<GameItem> twins) {
    List<Twin> found = new ArrayList<>();
    for (GameItem twin : twins) {
      String name = unlistedName(twin);
      Twin match =
          name != null && isTwinCandidate(twin) && !holdsLiveListing(twin, census)
              ? byName(twin, name)
              : null;
      if (match != null) {
        found.add(match);
      }
    }
    return found;
  }

  /**
   * Returns the folded name an unlisted twin goes by: its UEX name, else its name.
   *
   * @param twin the UEX-only row
   * @return the folded name, or {@code null} when the row carries none
   */
  @Nullable
  static String unlistedName(@NotNull GameItem twin) {
    String uexName = twin.getUexName();
    return UexIdentityCensus.nameKey(uexName != null ? uexName : twin.getName());
  }

  /**
   * Applies the name rules: the single visible game row carrying the name, else the {@code _GS} row
   * of two such rows.
   *
   * @param twin the UEX-only row
   * @param name the folded name the twin goes by
   * @return the merge, or {@code null} when no name rule finds a single game row
   */
  @Nullable
  private Twin byName(@NotNull GameItem twin, @NotNull String name) {
    List<GameItem> visible = new ArrayList<>();
    for (UUID id : namesakes.getOrDefault(name, Set.of())) {
      GameItem row = rows.get(id);
      if (row != null && isGameRow(row) && row.isSelectable()) {
        visible.add(row);
      }
    }
    if (visible.size() == 1) {
      return new Twin(twin.getId(), visible.getFirst().getId(), UexItemTwinRule.UNIQUE_NAME);
    }
    GameItem gsRow = visible.size() == 2 ? gsRow(visible.get(0), visible.get(1)) : null;
    return gsRow == null ? null : new Twin(twin.getId(), gsRow.getId(), UexItemTwinRule.GS_RECORD);
  }

  /**
   * Tells whether a merge's game row takes the twin's listing over.
   *
   * @param match a merge {@link #find} returned
   * @return whether its game row holds no live listing of its own
   */
  private boolean takesOver(@NotNull Twin match) {
    GameItem target = rows.get(match.targetId());
    return target != null && !holdsLiveListing(target, census);
  }

  /**
   * Tells whether a row carries a folded name as its name or its UEX name.
   *
   * @param row the row
   * @param name the folded name
   * @return whether it does
   */
  private static boolean carries(@NotNull GameItem row, @NotNull String name) {
    return name.equals(UexIdentityCensus.nameKey(row.getName()))
        || name.equals(UexIdentityCensus.nameKey(row.getUexName()));
  }

  /**
   * Returns the one of two rows whose class name is the other's plus {@code _GS}.
   *
   * @param first one row
   * @param second the other row
   * @return the {@code _GS} row, or {@code null} when the class names are no such pair
   */
  @Nullable
  private static GameItem gsRow(@NotNull GameItem first, @NotNull GameItem second) {
    if (supersedes(first, second)) {
      return first;
    }
    return supersedes(second, first) ? second : null;
  }

  /**
   * Tells whether a row's class name is another's plus {@code _GS}, ignoring case.
   *
   * @param successor the row that may hold the {@code _GS} record
   * @param old the row that may hold the old record
   * @return whether it does
   */
  private static boolean supersedes(@NotNull GameItem successor, @NotNull GameItem old) {
    String successorKey = P4kMatchKeys.fold(successor.getClassName());
    String oldKey = P4kMatchKeys.fold(old.getClassName());
    return successorKey != null
        && oldKey != null
        && !oldKey.isEmpty()
        && Objects.equals(P4kShipGoldStandard.oldClassName(successorKey), oldKey);
  }

  /**
   * A possible twin with its listing of the fetch.
   *
   * @param row the UEX-only row
   * @param listing the fetched listing of its UEX item id
   */
  record Listed(@NotNull GameItem row, @NotNull UexItemDto listing) {}

  /**
   * One twin and the game row it merges into.
   *
   * @param twinId the UEX-only row
   * @param targetId the game row
   * @param rule the evidence
   */
  record Twin(@NotNull UUID twinId, @NotNull UUID targetId, @NotNull UexItemTwinRule rule) {}
}
