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

package de.greluc.krt.profit.basetool.architecture.fixtures.web;

import de.greluc.krt.profit.basetool.backend.orgunit.api.SpecialCommand;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import java.util.Set;

/**
 * Planted violations: an eager to-one association, an eager to-many association, a {@code
 * squadron_id} join column, and a to-one and a to-many association typed to an {@code OrgUnit}
 * subclass.
 */
@Entity
public class FixtureEntity {

  @ManyToOne private FixtureEntity parent;

  @ManyToMany(fetch = FetchType.EAGER)
  private Set<FixtureEntity> peers;

  @ManyToOne
  @JoinColumn(name = "squadron_id")
  private FixtureEntity squadron;

  @ManyToOne(fetch = FetchType.LAZY)
  private Squadron executingStaffel;

  @ManyToMany private Set<SpecialCommand> commands;
}
