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

package de.greluc.krt.profit.basetool.backend.identity.api;

import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import java.util.Collection;
import java.util.Collections;
import java.util.Set;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The peer projection of a {@link UserDto}: the one shape a non-admin gets of another member, on
 * every surface that returns or embeds a user. Lives in the dependency-leaf {@code support}
 * package.
 */
public final class UserDtoRedaction {

  private UserDtoRedaction() {}

  /**
   * Returns the peer view every non-admin gets of another member (REQ-SEC-007): {@code id}, {@code
   * displayName}, {@code effectiveName}, {@code rank}, {@code description}, {@code inKeycloak},
   * {@code squadron}, {@code squadrons} and {@code version}. The {@code username} stays only when
   * the member has no display name, since it is then the name shown.
   *
   * @param dto the persisted user DTO, or {@code null}.
   * @return the peer-shaped DTO, or {@code null} when {@code dto} was {@code null}.
   */
  @Contract("null -> null; !null -> !null")
  public static @Nullable UserDto toPeerShape(@Nullable UserDto dto) {
    if (dto == null) {
      return null;
    }
    return new UserDto(
        dto.id(),
        hasDisplayName(dto) ? null : dto.username(),
        dto.displayName(),
        dto.effectiveName(),
        null,
        dto.rank(),
        dto.description(),
        null,
        null,
        null,
        false,
        false,
        dto.inKeycloak(),
        dto.squadron(),
        dto.squadrons(),
        dto.version(),
        null,
        null);
  }

  private static boolean hasDisplayName(UserDto dto) {
    return hasDisplayName(dto.displayName());
  }

  private static boolean hasDisplayName(@Nullable String displayName) {
    return displayName != null && !displayName.isBlank();
  }

  /**
   * Returns the peer view of a user reference: the {@code username} is dropped when a display name
   * is set, since the display name is then the name shown.
   *
   * @param reference the reference, or {@code null}
   * @return the peer-shaped reference, or {@code null} when {@code reference} was {@code null}
   */
  @Contract("null -> null; !null -> !null")
  public static @Nullable UserReferenceDto toPeerReference(@Nullable UserReferenceDto reference) {
    if (reference == null) {
      return null;
    }
    return new UserReferenceDto(
        reference.id(),
        hasDisplayName(reference.displayName()) ? null : reference.username(),
        reference.displayName(),
        reference.effectiveName(),
        reference.rank());
  }

  /**
   * Convenience overload used where a caller-dependent decision has already been made.
   *
   * @param dto the persisted user DTO, or {@code null}.
   * @param redact whether to apply the peer projection.
   * @return the peer-shaped DTO when {@code redact}, otherwise {@code dto} unchanged.
   */
  public static @Nullable UserDto toPeerShapeIf(@Nullable UserDto dto, boolean redact) {
    return redact ? toPeerShape(dto) : dto;
  }

  /**
   * Re-attaches the caller's own email to a DTO the mapper produced without it, for the {@code
   * /me*} self endpoints; every other projection keeps the email {@code null}.
   *
   * @param dto the email-free DTO from the mapper
   * @param user the caller's own entity, the source of the email
   * @return a copy of {@code dto} with {@code email} taken from {@code user}
   */
  public static @NotNull UserDto withSelfEmail(@NotNull UserDto dto, @NotNull User user) {
    return new UserDto(
        dto.id(),
        dto.username(),
        dto.displayName(),
        dto.effectiveName(),
        user.getEmail(),
        dto.rank(),
        dto.description(),
        dto.roles(),
        dto.permissions(),
        dto.lastReadAnnouncementId(),
        dto.isLogistician(),
        dto.isMissionManager(),
        dto.inKeycloak(),
        dto.squadron(),
        dto.squadrons(),
        dto.version(),
        dto.joinDate(),
        dto.discordLinked());
  }

  /**
   * Drops the stored {@code ADMIN} role from the caller's own DTO for a request whose token
   * withholds it (REQ-SEC-082): {@code roles} and {@code permissions} are recomputed from the other
   * stored roles, so the views show what the request is authorised for.
   *
   * @param dto the caller's own DTO
   * @param user the caller's own entity, the source of the stored roles
   * @return a copy of {@code dto} without the Admin role's name and without the permissions only it
   *     grants
   */
  public static @NotNull UserDto withoutAdminRole(@NotNull UserDto dto, @NotNull User user) {
    Set<Role> kept =
        user.getRoles().stream()
            .filter(role -> !Roles.ADMIN.equals(role.getCode()))
            .collect(Collectors.toSet());
    return new UserDto(
        dto.id(),
        dto.username(),
        dto.displayName(),
        dto.effectiveName(),
        dto.email(),
        dto.rank(),
        dto.description(),
        roleNames(kept),
        permissions(kept),
        dto.lastReadAnnouncementId(),
        dto.isLogistician(),
        dto.isMissionManager(),
        dto.inKeycloak(),
        dto.squadron(),
        dto.squadrons(),
        dto.version(),
        dto.joinDate(),
        dto.discordLinked());
  }

  /**
   * The display names of the given roles, as {@link UserDto#roles()} carries them.
   *
   * @param roles the stored roles, or {@code null}
   * @return the role names; empty for {@code null}
   */
  public static @NotNull Set<String> roleNames(@Nullable Collection<Role> roles) {
    if (roles == null) {
      return Collections.emptySet();
    }
    return roles.stream().map(Role::getName).collect(Collectors.toSet());
  }

  /**
   * The grantable permissions of the given roles, merged, as {@link UserDto#permissions()} carries
   * them.
   *
   * @param roles the stored roles, or {@code null}
   * @return the in-vocabulary permissions; empty for {@code null}
   */
  public static @NotNull Set<String> permissions(@Nullable Collection<Role> roles) {
    if (roles == null) {
      return Collections.emptySet();
    }
    return roles.stream().flatMap(Role::effectivePermissions).collect(Collectors.toSet());
  }
}
