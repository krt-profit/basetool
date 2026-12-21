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

package de.greluc.krt.profit.basetool.architecture.fixtures.exchangeleak;

import de.greluc.krt.profit.basetool.backend.kernel.GameText;
import lombok.Getter;

/** A stand-in for a catalogue entity whose display names and description are all game texts. */
@Getter
public class FixtureNamedEntry {

  /** The English display name, a game text. */
  @GameText private String name;

  /** The German display name, a game text. */
  @GameText private String nameDe;

  /** The English description, a game text. */
  @GameText private String description;
}
