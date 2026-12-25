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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPosition;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInReason;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One slot of a resolved loadout with the part that counts (REQ-LXCH-004). Absent optional fields
 * are left out.
 *
 * @param slot the slot's path
 * @param parentSlot the path of the next listed slot above it, or {@code null}
 * @param slotKind the equipment it takes
 * @param positions the position words of its name, in the order of the port name
 * @param number its number among the slots of the same parent, kind and positions, or {@code null}
 *     for the only one
 * @param minSize the smallest size it takes, or {@code null}
 * @param maxSize the largest size it takes, or {@code null}
 * @param fixed whether it takes its factory part only
 * @param settable whether an entry can name it
 * @param itemBt the part that counts, or {@code null} when the slot is empty or the part unknown
 * @param unknownPart whether it holds a factory part the catalogue does not know
 * @param memberSet whether the part, or the emptiness, is what the member set
 * @param standIn why the factory part counts instead of the member's, or {@code null}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExchangeResolvedSlotDto(
    @NotNull String slot,
    @Nullable String parentSlot,
    @NotNull LoadoutSlotKind slotKind,
    @NotNull @Unmodifiable List<SlotPosition> positions,
    @Nullable Integer number,
    @Nullable Integer minSize,
    @Nullable Integer maxSize,
    boolean fixed,
    boolean settable,
    @Nullable String itemBt,
    boolean unknownPart,
    boolean memberSet,
    @Nullable StandInReason standIn) {}
