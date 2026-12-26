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

package de.greluc.krt.profit.basetool.backend.privacy.api;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.PersonMentionSource.LinkKind;
import de.greluc.krt.profit.basetool.backend.platform.api.WithheldMentionOwners;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Replaces the text of a withheld hit by the member it belongs to (REQ-LOADOUT-051). */
@Component
public class WithheldMentions {

  private final Map<String, WithheldMentionOwners> ownersByTable;
  private final UserRepository users;

  /**
   * Indexes the modules' readers by table.
   *
   * @param owners every {@link WithheldMentionOwners} bean
   * @param users the members
   */
  public WithheldMentions(
      @NotNull List<WithheldMentionOwners> owners, @NotNull UserRepository users) {
    this.ownersByTable =
        owners.stream()
            .collect(
                Collectors.toUnmodifiableMap(WithheldMentionOwners::table, Function.identity()));
    this.users = users;
  }

  /**
   * Names the member of every hit in a table whose text is withheld. A row without a member keeps
   * its own id and gets no link.
   *
   * @param hits the hits of a search
   * @return the hits in the same order
   */
  public @NotNull List<PersonSearchHitDto> named(@NotNull List<PersonSearchHitDto> hits) {
    Map<String, UUID> owners = new HashMap<>();
    ownersByTable.forEach((table, source) -> {
      List<UUID> rows =
          hits.stream()
              .filter(hit -> table.equals(hit.table()))
              .map(PersonSearchHitDto::rowId)
              .filter(Objects::nonNull)
              .map(UUID::fromString)
              .toList();
      if (!rows.isEmpty()) {
        source.ownersOf(rows).forEach((row, owner) -> owners.put(row.toString(), owner));
      }
    });
    if (owners.isEmpty()) {
      return hits;
    }
    Map<UUID, String> names =
        users.findAllById(owners.values()).stream()
            .collect(Collectors.toMap(User::getId, User::getEffectiveName));
    return hits.stream()
        .map(hit -> {
          UUID owner = ownersByTable.containsKey(hit.table()) ? owners.get(hit.rowId()) : null;
          return owner == null ? hit : ofMember(hit, owner, names.get(owner));
        })
        .toList();
  }

  private static @NotNull PersonSearchHitDto ofMember(
      @NotNull PersonSearchHitDto hit, @NotNull UUID owner, @Nullable String name) {
    return new PersonSearchHitDto(
        hit.area(),
        hit.table(),
        hit.column(),
        owner.toString(),
        hit.snippet(),
        LinkKind.MEMBER.name(),
        name);
  }
}
