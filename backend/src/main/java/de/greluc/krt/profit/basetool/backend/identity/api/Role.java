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
import de.greluc.krt.profit.basetool.backend.kernel.Permissions;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.jetbrains.annotations.NotNull;

/** Role JPA entity. */
@Entity
@Getter
@Setter
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class Role extends AbstractEntity<Long> {

  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  /**
   * Stable, machine-readable role identifier (e.g. {@code ADMIN}, {@code KRT_MEMBER}), set at seed
   * time and immutable. The seed logic matches on this code, so renaming the display label {@link
   * #name} never changes the role's identity.
   */
  @Column(unique = true, nullable = false, updatable = false, length = 64)
  private String code;

  @Column(unique = true, nullable = false)
  private String name;

  @Column(columnDefinition = "TEXT")
  private String description;

  /** Expected-version counter for description edits, independent of permission edits. */
  @Column(nullable = false)
  private Long descriptionVersion = 0L;

  /** Expected-version counter for permission edits, independent of description edits. */
  @Column(nullable = false)
  private Long permissionsVersion = 0L;

  /** The stored permissions; written through {@link #setPermissions(Set)}, which copies them. */
  @ElementCollection(fetch = FetchType.LAZY)
  @CollectionTable(name = "role_permissions", joinColumns = @JoinColumn(name = "role_id"))
  @Column(name = "permission")
  @ToString.Exclude
  private Set<String> permissions = new HashSet<>();

  /**
   * Replaces the stored permissions with a copy of the given ones, {@code null} members included,
   * so the caller's set stays independent of the role.
   *
   * @param permissions the new permissions
   */
  public void setPermissions(@NotNull Set<String> permissions) {
    this.permissions = new HashSet<>(permissions);
  }

  /**
   * Returns the stored permissions that can be granted as authorities.
   *
   * @return the in-vocabulary permissions
   */
  public Stream<String> effectivePermissions() {
    return permissions.stream().filter(Permissions::isKnown);
  }
}
