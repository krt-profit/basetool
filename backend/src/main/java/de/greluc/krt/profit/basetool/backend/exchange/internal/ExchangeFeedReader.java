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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangePatchChangeRefDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeRemovedByDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTombstoneDto;
import de.greluc.krt.profit.basetool.backend.patchchange.api.PatchChangeLabels;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;

/**
 * Reads the change feed for the exchange's resource feeds: where a snapshot starts, whether a
 * cursor is still served, and which keys changed after a position (REQ-XCH-013, ADR-0224).
 */
@Service
@RequiredArgsConstructor
public class ExchangeFeedReader {

  /** The largest page a client may ask for, the published schema's limit. */
  public static final int MAX_LIMIT = 1000;

  /** The page size when the client names none. */
  public static final int DEFAULT_LIMIT = 500;

  /** The id before every row, which starts a snapshot. */
  private static final UUID FIRST = new UUID(0, 0);

  private final ExchangeChangeRepository changeRepository;
  private final ExchangeInstallationRepository installationRepository;
  private final ExchangeChangeRetentionService retentionService;
  private final PatchChangeLabels patchChangeLabels;

  /**
   * Clamps a requested page size.
   *
   * @param limit the requested size
   * @return the size, from 1 to {@value #MAX_LIMIT}
   */
  public static int pageSize(int limit) {
    return Math.clamp(limit, 1, MAX_LIMIT);
  }

  /**
   * Answers one page of a resource whose snapshot pages by row id and then hands over to the feed:
   * without a cursor the first page of a new snapshot, with a snapshot cursor its next page, with a
   * feed cursor the changes after it.
   *
   * @param cursor the cursor the client echoed, or {@code null} for a new snapshot
   * @param limit the requested page size
   * @param snapshot reads a snapshot page
   * @param feed reads a feed page
   * @param <P> the resource's page
   * @return the page
   * @throws ExchangeProblemException {@code 410 CURSOR_EXPIRED} for a cursor older than the
   *     retained changes or not issued by the server
   */
  public <P> @NotNull P answer(
      @Nullable String cursor,
      int limit,
      @NotNull SnapshotPage<P> snapshot,
      @NotNull FeedPage<P> feed) {
    int size = pageSize(limit);
    if (cursor == null) {
      return snapshot.read(snapshotStart(), FIRST, size);
    }
    ExchangeFeedCursor position = resume(cursor);
    UUID afterId = position.afterId();
    return afterId != null
        ? snapshot.read(position.position(), afterId, size)
        : feed.read(position.position(), size);
  }

  /**
   * Cuts a snapshot page from rows read one beyond it and positions the next page: the snapshot's
   * next row, or the feed at the snapshot's position once the snapshot is through.
   *
   * @param rows the rows, at most one more than the page
   * @param size the page size
   * @param at the feed position the snapshot was taken at
   * @param id a row's id
   * @param <T> the row
   * @return the page's rows and the next cursor
   */
  public static <T> @NotNull Slice<T> slice(
      @NotNull List<T> rows,
      int size,
      @NotNull ExchangeFeedPosition at,
      @NotNull Function<T, UUID> id) {
    boolean more = rows.size() > size;
    List<T> delivered = more ? rows.subList(0, size) : rows;
    return new Slice<>(
        List.copyOf(delivered),
        afterSnapshotPage(at, more ? id.apply(delivered.getLast()) : null),
        more);
  }

  /**
   * Positions the page after a snapshot page: the snapshot's next row, or the feed at the
   * snapshot's position once the snapshot is through.
   *
   * @param at the feed position the snapshot was taken at
   * @param last the page's last row while more follow, or {@code null} after the last page
   * @return the next cursor
   */
  static @NotNull String afterSnapshotPage(@NotNull ExchangeFeedPosition at, @Nullable UUID last) {
    return last == null
        ? ExchangeFeedCursor.feed(at).format()
        : ExchangeFeedCursor.snapshot(at, last).format();
  }

  /**
   * Returns the position a new snapshot is taken at: every finished transaction is in the rows it
   * reads, every later one follows in the feed.
   *
   * @return the position
   */
  public @NotNull ExchangeFeedPosition snapshotStart() {
    return new ExchangeFeedPosition(changeRepository.watermark(), 0);
  }

  /**
   * Reads a cursor a client echoed and checks that the feed still holds everything after it.
   *
   * @param cursor the cursor
   * @return the cursor's position
   * @throws ExchangeProblemException {@code 410 CURSOR_EXPIRED} for a cursor the server did not
   *     issue or one older than the retained changes
   */
  public @NotNull ExchangeFeedCursor resume(@NotNull String cursor) {
    ExchangeFeedCursor parsed = ExchangeFeedCursor.parse(cursor);
    if (parsed.position().isBefore(retentionService.horizon())) {
      throw ExchangeProblemException.cursorExpired();
    }
    return parsed;
  }

  /**
   * Returns the keys of one resource that changed after a position, each once in the order of its
   * latest change, only from finished transactions.
   *
   * @param member the member
   * @param resource the resource
   * @param after the position
   * @param size the page size
   * @return the keys, how each was last removed, and where the next page starts
   */
  public @NotNull Changes changes(
      @NotNull UUID member,
      @NotNull ExchangeFeedResource resource,
      @NotNull ExchangeFeedPosition after,
      int size) {
    return changes(member, EnumSet.of(resource), after, size);
  }

  /**
   * Returns the keys of some resources that changed after a position, each once in the order of its
   * latest change, only from finished transactions.
   *
   * @param member the member
   * @param resources the resources, whose keys name the same entities; never empty
   * @param after the position
   * @param size the page size
   * @return the keys, how each was last changed, and where the next page starts
   */
  public @NotNull Changes changes(
      @NotNull UUID member,
      @NotNull Set<ExchangeFeedResource> resources,
      @NotNull ExchangeFeedPosition after,
      int size) {
    long watermark = changeRepository.watermark();
    return page(
        member,
        after,
        size,
        watermark,
        changeRepository.findChangedKeys(
            member,
            resources.stream().map(Enum::name).toList(),
            after.tx(),
            after.seq(),
            watermark,
            size + 1));
  }

  /**
   * Returns the org-stock lot keys of the given units' pools that changed after a position, each
   * once in the order of its latest change, only from finished transactions (REQ-XCH-042).
   *
   * @param member the member the client reads for, whose own installations a tombstone names
   * @param units the units whose pools the member reads now
   * @param after the position
   * @param size the page size
   * @return the keys, how each was last removed, and where the next page starts
   */
  public @NotNull Changes orgChanges(
      @NotNull UUID member,
      @NotNull Collection<UUID> units,
      @NotNull ExchangeFeedPosition after,
      int size) {
    long watermark = changeRepository.watermark();
    return page(
        member,
        after,
        size,
        watermark,
        units.isEmpty()
            ? List.of()
            : changeRepository.findChangedOrgKeys(
                units, after.tx(), after.seq(), watermark, size + 1));
  }

  /**
   * Cuts the changed keys to one page and positions the next one.
   *
   * @param member the member the client reads for
   * @param after the position the page starts after
   * @param size the page size
   * @param watermark the oldest transaction id still running when the keys were read
   * @param changed up to {@code size + 1} changed keys in feed order
   * @return the page's keys and the next position
   */
  private @NotNull Changes page(
      @NotNull UUID member,
      @NotNull ExchangeFeedPosition after,
      int size,
      long watermark,
      @NotNull List<ExchangeChangeRepository.ChangedKey> changed) {
    boolean more = changed.size() > size;
    List<ExchangeChangeRepository.ChangedKey> delivered = more ? changed.subList(0, size) : changed;
    return new Changes(
        delivered.stream().map(ExchangeChangeRepository.ChangedKey::getEntityKey).toList(),
        removals(member, delivered),
        next(after, watermark, delivered, more),
        more);
  }

  /**
   * Returns the job orders announced after a position in the logs of the given units or in the
   * member's own log, each once in the order of its latest entry, only from finished transactions
   * (REQ-OXCH-003).
   *
   * @param member the member whose own log is read
   * @param units the units the member reads through now
   * @param after the position
   * @param size the page size
   * @return the keys with the instant of their latest entry, and where the next page starts
   */
  public @NotNull DatedChanges jobOrderChanges(
      @NotNull UUID member,
      @NotNull Collection<UUID> units,
      @NotNull ExchangeFeedPosition after,
      int size) {
    long watermark = changeRepository.watermark();
    List<ExchangeChangeRepository.AnnouncedKey> announced =
        changeRepository.findAnnouncedJobOrders(
            units, member, after.tx(), after.seq(), watermark, size + 1);
    boolean more = announced.size() > size;
    List<ExchangeChangeRepository.AnnouncedKey> delivered =
        more ? announced.subList(0, size) : announced;
    return new DatedChanges(
        delivered.stream()
            .map(key -> new DatedChange(key.getEntityKey(), key.getChangedAt()))
            .toList(),
        next(after, watermark, delivered, more),
        more);
  }

  /**
   * Positions the page after the delivered keys: at the last of them while more follow, else at the
   * watermark unless the page started beyond it.
   *
   * @param after the position the page starts after
   * @param watermark the oldest transaction id still running when the keys were read
   * @param delivered the page's keys in feed order
   * @param more whether more keys follow now
   * @return the next page's position
   */
  private static @NotNull ExchangeFeedPosition next(
      @NotNull ExchangeFeedPosition after,
      long watermark,
      @NotNull List<? extends ExchangeChangeRepository.ChangedKey> delivered,
      boolean more) {
    if (more) {
      ExchangeChangeRepository.ChangedKey last = delivered.getLast();
      return new ExchangeFeedPosition(last.getTx(), last.getSeq());
    }
    ExchangeFeedPosition caughtUp = new ExchangeFeedPosition(watermark, 0);
    return after.isBefore(caughtUp) ? caughtUp : after;
  }

  /**
   * Describes how each delivered key was last changed, for the tombstone of one that is gone.
   *
   * @param member the member
   * @param delivered the delivered keys
   * @return the removal by key
   */
  private @NotNull Map<String, Removal> removals(
      @NotNull UUID member, @NotNull List<ExchangeChangeRepository.ChangedKey> delivered) {
    if (delivered.isEmpty()) {
      return new HashMap<>();
    }
    Map<Long, ExchangeChangeRepository.Origin> latest =
        changeRepository
            .findOrigins(
                delivered.stream().map(ExchangeChangeRepository.ChangedKey::getSeq).toList())
            .stream()
            .collect(
                Collectors.toMap(ExchangeChangeRepository.Origin::getSeq, Function.identity()));
    Map<String, String> installations = installationIds(member, latest.values());
    Map<UUID, String> patchLabels =
        patchChangeLabels.labels(
            latest.values().stream()
                .map(ExchangeChangeRepository.Origin::getSourcePatchChange)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
    Map<String, Removal> removals = new HashMap<>();
    for (ExchangeChangeRepository.ChangedKey key : delivered) {
      ExchangeChangeRepository.Origin change = Objects.requireNonNull(latest.get(key.getSeq()));
      removals.put(
          key.getEntityKey(),
          new Removal(
              change.getChangedAt(),
              new ExchangeRemovedByDto(
                  change.getSourceChannel(),
                  change.getSourceClient(),
                  change.getSourceKey() == null
                      ? null
                      : installations.get(change.getSourceClient() + "|" + change.getSourceKey()),
                  ExchangePatchChangeRefDto.of(change.getSourcePatchChange(), patchLabels))));
    }
    return removals;
  }

  /**
   * Resolves the installation ids of the clients that made the given changes.
   *
   * @param member the member
   * @param changes the changes
   * @return the opaque installation id by {@code client|key}
   */
  private @NotNull Map<String, String> installationIds(
      @NotNull UUID member, @NotNull Collection<ExchangeChangeRepository.Origin> changes) {
    List<String> keys =
        changes.stream()
            .map(ExchangeChangeRepository.Origin::getSourceKey)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
    if (keys.isEmpty()) {
      return Map.of();
    }
    return installationRepository.findAllByUserAndKeys(member, keys).stream()
        .collect(
            Collectors.toMap(
                (ExchangeInstallation i) ->
                    i.getClient().getClientId() + "|" + i.getKeyThumbprint(),
                i -> i.getId().toString(),
                (a, _) -> a));
  }

  /**
   * The keys of one feed page.
   *
   * @param keys the changed keys in feed order
   * @param removals how each key was last changed
   * @param next where the next page starts
   * @param more whether more changes follow now
   */
  public record Changes(
      @NotNull @Unmodifiable List<String> keys,
      @NotNull Map<String, Removal> removals,
      @NotNull ExchangeFeedPosition next,
      boolean more) {

    /**
     * Builds the tombstone of a key that is gone.
     *
     * @param key the key as the feed recorded it
     * @param opaqueKey the key as the client knows it
     * @return the tombstone
     */
    public @NotNull ExchangeTombstoneDto tombstone(@NotNull String key, @NotNull String opaqueKey) {
      Removal removal = Objects.requireNonNull(removals.get(key));
      return new ExchangeTombstoneDto(opaqueKey, removal.at(), removal.by());
    }

    /**
     * The cursor of the next page.
     *
     * @return the cursor
     */
    public @NotNull String nextCursor() {
      return ExchangeFeedCursor.feed(next).format();
    }

    /**
     * Reads the page's keys as row ids, for a resource keyed by its row's id.
     *
     * @return the ids in feed order
     */
    public @NotNull @Unmodifiable List<UUID> ids() {
      return keys.stream().map(UUID::fromString).toList();
    }

    /**
     * Splits the page's keys, in feed order, into the entries the reader still finds and the
     * tombstones of the rest, each named as the feed recorded it.
     *
     * @param current the current entry by key; a key that is gone is absent
     * @param <D> the entry
     * @return the entries and the tombstones
     */
    public <D> @NotNull Split<D> split(@NotNull Map<String, D> current) {
      List<D> items = new ArrayList<>();
      List<ExchangeTombstoneDto> removed = new ArrayList<>();
      for (String key : keys) {
        D entry = current.get(key);
        if (entry != null) {
          items.add(entry);
        } else {
          removed.add(tombstone(key, key));
        }
      }
      return new Split<>(items, removed);
    }
  }

  /**
   * One feed page's entries and tombstones, in feed order.
   *
   * @param items the entries the reader still finds
   * @param removed the tombstones of the keys that are gone
   * @param <D> the entry
   */
  public record Split<D>(
      @NotNull @Unmodifiable List<D> items,
      @NotNull @Unmodifiable List<ExchangeTombstoneDto> removed) {

    /**
     * Copies the lists so the split stays immutable.
     *
     * @param items the entries
     * @param removed the tombstones
     */
    public Split {
      items = List.copyOf(items);
      removed = List.copyOf(removed);
    }
  }

  /**
   * The keys of one feed page whose removal names no writer.
   *
   * @param changes the changed keys in feed order
   * @param next where the next page starts
   * @param more whether more changes follow now
   */
  public record DatedChanges(
      @NotNull @Unmodifiable List<DatedChange> changes,
      @NotNull ExchangeFeedPosition next,
      boolean more) {

    /**
     * The cursor of the next page.
     *
     * @return the cursor
     */
    public @NotNull String nextCursor() {
      return ExchangeFeedCursor.feed(next).format();
    }
  }

  /**
   * A changed key with the instant of its latest entry.
   *
   * @param key the key as the feed recorded it
   * @param at when its latest entry was written
   */
  public record DatedChange(@NotNull String key, @NotNull Instant at) {}

  /**
   * When and by whom a key was last changed.
   *
   * @param at when
   * @param by who, as the tombstone names it
   */
  public record Removal(@NotNull Instant at, @NotNull ExchangeRemovedByDto by) {}

  /**
   * Reads one snapshot page of a resource.
   *
   * @param <P> the resource's page
   */
  @FunctionalInterface
  public interface SnapshotPage<P> {

    /**
     * Reads the page.
     *
     * @param at the feed position the snapshot was taken at
     * @param afterId the last row delivered, the zero id for the first page
     * @param size the page size
     * @return the page
     */
    @NotNull
    P read(@NotNull ExchangeFeedPosition at, @NotNull UUID afterId, int size);
  }

  /**
   * Reads one feed page of a resource.
   *
   * @param <P> the resource's page
   */
  @FunctionalInterface
  public interface FeedPage<P> {

    /**
     * Reads the page.
     *
     * @param after the last change delivered
     * @param size the page size
     * @return the page
     */
    @NotNull
    P read(@NotNull ExchangeFeedPosition after, int size);
  }

  /**
   * One snapshot page's rows and the cursor of the next page.
   *
   * @param items the rows
   * @param next the next cursor
   * @param more whether the snapshot has more rows
   * @param <T> the row
   */
  public record Slice<T>(
      @NotNull @Unmodifiable List<T> items, @NotNull String next, boolean more) {}
}
