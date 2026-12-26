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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipFreight;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipFuel;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipInsurance;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Builds catalogue ship records that state an identity, a name and a variant group only. */
final class P4kTestShips {

  /** Non-instantiable holder of static factories. */
  private P4kTestShips() {}

  /**
   * Builds a ship record without facts, description, role, career or insurance.
   *
   * @param guid the Record GUID
   * @param className the Record name
   * @param name the English name, an unattested text
   * @param playability the playability as the catalogue writes it, or {@code null}
   * @param variantOf the GUID of its variant group's base, an unattested link, or {@code null}
   * @return the record, every fact absent
   */
  @NotNull
  static P4kShipDto bare(
      @NotNull UUID guid,
      @NotNull String className,
      @NotNull String name,
      @Nullable String playability,
      @Nullable UUID variantOf) {
    return new P4kShipDto(
        guid.toString(),
        className,
        null,
        P4kValueOrigin.ENCRYPTED,
        P4kLocalisedText.unattested(null, name, null),
        null,
        P4kSourced.absent(),
        P4kSourced.of(playability, P4kValueOrigin.ENCRYPTED),
        variantOf == null
            ? P4kSourced.absent()
            : new P4kSourced<>(variantOf.toString(), P4kValueOrigin.ENCRYPTED),
        null,
        null,
        P4kSourced.absent(),
        P4kSourced.absent(),
        P4kSourced.absent(),
        P4kSourced.absent(),
        P4kSourced.absent(),
        P4kSourced.absent(),
        P4kSourced.absent(),
        P4kSourced.absent(),
        null,
        P4kShipFreight.UNSTATED,
        P4kSourced.absent(),
        null,
        P4kShipInsurance.NONE,
        P4kShipFuel.UNSTATED);
  }
}
