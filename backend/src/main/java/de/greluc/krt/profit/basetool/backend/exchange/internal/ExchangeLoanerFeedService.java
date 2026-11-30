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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeItemRefDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoanerDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoanerPageDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTombstoneDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.LoanerExchangeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.LoanerExchangeRepository.ExchangeLoanerRow;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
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
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The member's loaners as a snapshot and a change feed for exchange clients (REQ-XCH-058), with the
 * same cursor, paging and tombstones as the ships (REQ-XCH-013).
 *
 * <p>A loaner carries its type, the distinct types of the member's own ships that grant it, its
 * location, fitted mark, org unit and hide mark; never a name, insurance, origin or purchase data,
 * and never a granting ship's id or name. Hidden loaners are served with their mark. Every page
 * served counts as a hangar read of the client.
 */
@Service
@RequiredArgsConstructor
public class ExchangeLoanerFeedService {

  /** Orders granting types by name, case-insensitively, then by id. */
  private static final Comparator<ExchangeItemRefDto> BY_NAME =
      Comparator.comparing(
              (ExchangeItemRefDto ref) -> Objects.requireNonNull(ref.name()),
              String.CASE_INSENSITIVE_ORDER)
          .thenComparing(ExchangeItemRefDto::bt);

  private final LoanerExchangeRepository loaners;
  private final ShipTypeRepository shipTypes;
  private final ExchangeFeedReader feedReader;
  private final ExchangeHangarRefs refs;
  private final ExchangeHangarMetrics metrics;

  /**
   * Returns one page of the member's loaners and counts it as a hangar read of the client.
   *
   * @param caller the client, installation and member
   * @param cursor the cursor the client echoed, or {@code null} for a new snapshot
   * @param limit the page size, clamped to {@code 1..}{@value ExchangeFeedReader#MAX_LIMIT}
   * @return the page
   * @throws ExchangeProblemException {@code 410 CURSOR_EXPIRED} for a cursor older than the
   *     retained changes or not issued by the server
   */
  @Transactional(readOnly = true)
  public @NotNull ExchangeLoanerPageDto page(
      @NotNull ExchangeCaller caller, @Nullable String cursor, int limit) {
    ExchangeLoanerPageDto page =
        feedReader.answer(
            cursor,
            limit,
            (at, afterId, size) -> snapshot(caller.member(), at, afterId, size),
            (after, size) -> feed(caller.member(), after, size));
    metrics.countRead(caller.clientId(), HangarExchangeReadRoute.LOANERS);
    return page;
  }

  /**
   * Reads one snapshot page.
   *
   * @param member the member
   * @param at the feed position the snapshot was taken at
   * @param afterId the last loaner delivered
   * @param size the page size
   * @return the page
   */
  private @NotNull ExchangeLoanerPageDto snapshot(
      @NotNull UUID member, @NotNull ExchangeFeedPosition at, @NotNull UUID afterId, int size) {
    ExchangeFeedReader.Slice<ExchangeLoanerRow> page =
        ExchangeFeedReader.slice(
            loaners.findExchangeLoaners(member, afterId, PageRequest.of(0, size + 1)),
            size,
            at,
            ExchangeLoanerRow::id);
    return new ExchangeLoanerPageDto(toDtos(page.items()), List.of(), page.next(), page.more());
  }

  /**
   * Reads one feed page: each loaner changed after the position, once, with its current state or a
   * tombstone when the member no longer holds it.
   *
   * @param member the member
   * @param after the position
   * @param size the page size
   * @return the page
   */
  private @NotNull ExchangeLoanerPageDto feed(
      @NotNull UUID member, @NotNull ExchangeFeedPosition after, int size) {
    ExchangeFeedReader.Changes changes =
        feedReader.changes(member, ExchangeFeedResource.LOANER, after, size);
    Map<String, ExchangeLoanerRow> current =
        changes.keys().isEmpty()
            ? Map.of()
            : loaners
                .findExchangeLoanersByIds(
                    member, changes.keys().stream().map(UUID::fromString).toList())
                .stream()
                .collect(Collectors.toMap(row -> row.id().toString(), Function.identity()));
    Map<String, ExchangeLoanerDto> mapped =
        toDtos(current.values()).stream()
            .collect(Collectors.toMap(ExchangeLoanerDto::loanerId, Function.identity()));
    List<ExchangeLoanerDto> items = new ArrayList<>();
    List<ExchangeTombstoneDto> removed = new ArrayList<>();
    for (String key : changes.keys()) {
      ExchangeLoanerDto loaner = mapped.get(key);
      if (loaner != null) {
        items.add(loaner);
      } else {
        removed.add(changes.tombstone(key, key));
      }
    }
    return new ExchangeLoanerPageDto(items, removed, changes.nextCursor(), changes.more());
  }

  /**
   * Maps loaner rows, reading the starmap GUIDs of their locations and the names of their granting
   * types in one query each.
   *
   * @param rows the rows, in the order to keep
   * @return the feed entries
   */
  private @NotNull List<ExchangeLoanerDto> toDtos(@NotNull Collection<ExchangeLoanerRow> rows) {
    if (rows.isEmpty()) {
      return List.of();
    }
    Map<UUID, UUID> guids = refs.guids(rows.stream().map(ExchangeLoanerRow::locationId).toList());
    Map<UUID, ExchangeItemRefDto> granting = grantingTypes(rows);
    return rows.stream().map(row -> toDto(row, guids, granting)).toList();
  }

  /**
   * Reads the granting types of the given loaners in one query.
   *
   * @param rows the loaners
   * @return the reference by ship type id; a type merged away since the reconciler stored it is
   *     absent, and the merge's reconcile brings the loaner into the feed again
   */
  private @NotNull Map<UUID, ExchangeItemRefDto> grantingTypes(
      @NotNull Collection<ExchangeLoanerRow> rows) {
    Set<UUID> ids =
        rows.stream()
            .map(ExchangeLoanerRow::grantingTypeIds)
            .filter(Objects::nonNull)
            .flatMap(List::stream)
            .collect(Collectors.toSet());
    if (ids.isEmpty()) {
      return Map.of();
    }
    return shipTypes.findAllById(ids).stream()
        .collect(
            Collectors.toMap(
                ShipType::getId,
                type ->
                    new ExchangeItemRefDto(
                        type.getId().toString(), ExchangeNames.cut(type.getName()))));
  }

  /**
   * Maps a loaner.
   *
   * @param row the loaner
   * @param guids the starmap GUID by location id
   * @param granting the granting type reference by ship type id
   * @return the feed entry
   */
  private static @NotNull ExchangeLoanerDto toDto(
      @NotNull ExchangeLoanerRow row,
      @NotNull Map<UUID, UUID> guids,
      @NotNull Map<UUID, ExchangeItemRefDto> granting) {
    List<UUID> grantingIds = row.grantingTypeIds() == null ? List.of() : row.grantingTypeIds();
    return new ExchangeLoanerDto(
        row.id().toString(),
        row.version() == null ? 0 : row.version(),
        new ExchangeItemRefDto(row.shipTypeId().toString(), ExchangeNames.cut(row.shipTypeName())),
        grantingIds.stream().map(granting::get).filter(Objects::nonNull).sorted(BY_NAME).toList(),
        ExchangeHangarRefs.location(
            row.locationName(), row.locationId(), row.uexCityId(), row.uexSpaceStationId(), guids),
        row.fitted(),
        ExchangeHangarRefs.orgUnit(row.orgUnit()),
        row.orgUnitVersion(),
        row.hidden());
  }
}
