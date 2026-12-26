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

package de.greluc.krt.profit.basetool.frontend.traderoute.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import de.greluc.krt.profit.basetool.frontend.kernel.model.UserReferenceDto;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code FlightLoadingJob}: one purchase or sale of one commodity by
 * one ship at one stop of a flight (REQ-TRADE-139). Prices are aUEC per SCU.
 *
 * @param id its id
 * @param stop the position of the stop, counted from zero
 * @param ship the number of the ship, counted from zero
 * @param commodityId the commodity
 * @param commodityName its name, or {@code null} when the catalogue no longer has it
 * @param side whether it is bought or sold
 * @param plannedScu the planned quantity
 * @param plannedPrice the planned price
 * @param actualScu what was traded, or {@code null} while the job is not ticked
 * @param actualPrice the actual price, or {@code null} while the job is not ticked
 * @param version the version a write has to name
 * @param tickedBy who ticked it in a mission flight, or {@code null}
 */
@DtoMirror
public record FlightLoadingJob(
    UUID id,
    int stop,
    int ship,
    UUID commodityId,
    String commodityName,
    @BackendEnumAsString String side,
    int plannedScu,
    BigDecimal plannedPrice,
    Integer actualScu,
    BigDecimal actualPrice,
    long version,
    UserReferenceDto tickedBy) {}
