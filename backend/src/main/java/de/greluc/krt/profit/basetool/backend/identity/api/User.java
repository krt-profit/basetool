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

import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.OptimisticLock;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;

/** User JPA entity. */
@Entity
@Table(name = "app_user")
@EntityListeners(RegistrationQueueListener.class)
@Getter
@Setter
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class User extends AbstractEntity<UUID> {

  @Getter(onMethod_ = @__(@Override))
  @Id
  private UUID id;

  @Override
  public boolean isNew() {
    return getVersion() == null;
  }

  @Setter(onParam_ = @__(@Nullable))
  private String username;

  @Nullable private String displayName;
  @Nullable private String email;

  @Min(1)
  @Max(20)
  @Column(name = "user_rank")
  private Integer rank;

  @Nullable
  @Column(columnDefinition = "TEXT")
  private String description;

  @Column(name = "last_read_announcement_id")
  private UUID lastReadAnnouncementId;

  @Column(name = "in_keycloak")
  private boolean inKeycloak = true;

  /**
   * When the roster sync observed this account missing from Keycloak, i.e. when {@link #inKeycloak}
   * became {@code false} (REQ-SEC-059); {@code null} while the account is present, and cleared when
   * it returns. Its age lets a guard detect local rows left undeleted after the Keycloak account
   * was removed.
   */
  @Nullable
  @Column(name = "keycloak_absent_since")
  private Instant keycloakAbsentSince;

  /**
   * The Keycloak account's {@code enabled} flag as of the last roster sync (ADR-0129), distinct
   * from the presence flag {@link #inKeycloak}. Written only by the roster sync; while it is {@code
   * false} the login path refuses every token of the account and the acting-member guard refuses to
   * act for it (REQ-SEC-088). Defaults to {@code true} so a row not yet synced is not locked out.
   */
  @Column(name = "enabled_in_keycloak", nullable = false)
  private boolean enabledInKeycloak = true;

  @Nullable
  @Column(name = "join_date")
  private LocalDate joinDate;

  /**
   * The linked Discord account id (a numeric snowflake as text), persisted from the {@code
   * discord_user_id} token claim on login; {@code null} for credential-only users and unique per
   * user. Records the federation link only; the membership gate lives in the Keycloak SPI
   * (REQ-DATA-006).
   */
  @Nullable
  @Column(name = "discord_user_id", unique = true)
  private String discordUserId;

  /**
   * The user's Discord server nickname in the das-kartell guild, captured best-effort from the
   * {@code discord_guild_nickname} token claim at each Discord login and shown only in the admin
   * registration-approval queue (REQ-DATA-018). {@code null} when unset or not captured; grants
   * nothing.
   */
  @Nullable
  @Column(name = "discord_guild_nickname")
  private String discordGuildNickname;

  /**
   * The member's optional RSI account handle, entered on their own profile and unique across
   * members case-insensitively (REQ-SEC-072). Visible to the member and {@code ADMIN} only.
   */
  @Nullable
  @ToString.Exclude
  @Column(name = "rsi_handle", length = 60)
  private String rsiHandle;

  /**
   * Account approval lifecycle (REQ-SEC-017). Every new non-admin registration is set to {@link
   * ApprovalStatus#PENDING} by {@link UserService} and holds only {@code ROLE_PENDING_APPROVAL}
   * until an admin approves; the field default {@link ApprovalStatus#ACTIVE} covers admin bootstrap
   * and direct construction.
   */
  @Enumerated(EnumType.STRING)
  @Column(name = "approval_status", nullable = false)
  private ApprovalStatus approvalStatus = ApprovalStatus.ACTIVE;

  /** When the registration was approved/rejected; {@code null} while still {@code PENDING}. */
  @Nullable
  @Column(name = "approved_at")
  private Instant approvedAt;

  /**
   * The admin who approved/rejected this registration; {@code null} while still {@code PENDING}.
   */
  @Nullable
  @Column(name = "approved_by_id")
  private UUID approvedById;

  /**
   * Whether the account may be granted its full authorities. {@code true} only for {@link
   * ApprovalStatus#ACTIVE}; {@code PENDING} and {@code REJECTED} accounts receive no authorities.
   *
   * @return {@code true} iff the approval status is {@link ApprovalStatus#ACTIVE}
   */
  public boolean isApproved() {
    return approvalStatus == ApprovalStatus.ACTIVE;
  }

  /**
   * Whether the account is active: approved, and present and enabled in Keycloak as of the last
   * roster sync.
   *
   * @return {@code true} iff the account is approved, present and enabled
   */
  public boolean isActiveAccount() {
    return isApproved() && inKeycloak && enabledInKeycloak;
  }

  public String getEffectiveName() {
    return (displayName != null && !displayName.isBlank()) ? displayName : username;
  }

  /**
   * The user's stored roles. A change bumps {@link #rolesVersion}, never the row {@code @Version},
   * so a role change and an edit of the user record do not collide (REQ-SEC-088, ADR-0355). Read
   * through {@link #getRoles()}; changed through {@link #addRole(Role)} / {@link
   * #removeRole(String)}.
   */
  @ManyToMany(fetch = FetchType.LAZY)
  @JoinTable(
      name = "user_roles",
      joinColumns = @JoinColumn(name = "user_id"),
      inverseJoinColumns = @JoinColumn(name = "role_id"))
  @ToString.Exclude
  @OptimisticLock(excluded = true)
  @Getter(AccessLevel.NONE)
  private Set<Role> roles = new HashSet<>();

  /**
   * Optimistic counter of {@link #roles}, independent of the row {@code @Version}. Written only by
   * the conditional updates of {@link UserRepository#bumpRolesVersionIfMatches} and {@link
   * UserRepository#bumpRolesVersion}, so an entity save never overwrites it; the writer mirrors the
   * bumped value into the loaded entity (ADR-0355).
   */
  @Column(name = "roles_version", nullable = false, insertable = false, updatable = false)
  @OptimisticLock(excluded = true)
  private long rolesVersion;

  /**
   * Returns the stored roles; mutations go through {@link #addRole(Role)} / {@link
   * #removeRole(String)}.
   *
   * @return an unmodifiable view of the user's roles
   */
  @NotNull
  @UnmodifiableView
  public Set<Role> getRoles() {
    return Collections.unmodifiableSet(roles);
  }

  /**
   * Adds a role to the stored set. It does not move {@link #rolesVersion}; a persisted user's role
   * change goes through {@code RoleSetWriter}, which does.
   *
   * @param role the role to grant
   */
  public void addRole(@NotNull Role role) {
    roles.add(role);
  }

  /**
   * Removes the role with the given code from the stored set. It does not move {@link
   * #rolesVersion}; a persisted user's role change goes through {@code RoleSetWriter}, which does.
   *
   * @param code the stable code of the role to withdraw
   */
  public void removeRole(@NotNull String code) {
    roles.removeIf(held -> code.equals(held.getCode()));
  }
}
