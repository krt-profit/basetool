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
import de.greluc.krt.profit.basetool.backend.kernel.GameText;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.Nullable;

/**
 * A contract that draws from a {@link BlueprintPool} (REQ-P4K-106), named by the GUID of its
 * generator record and its contract id.
 *
 * @param generatorGuid the P4K GUID of the contract generator record, or {@code null}
 * @param generatorRecordPath the generator's record path, or {@code null}
 * @param contractId the id of the contract within its generator, or {@code null}
 * @param title the English contract title, a game text, or {@code null}
 * @param titleDe the German contract title, a game text, or {@code null}
 * @param chance the chance that the contract draws from the pool, or {@code null}
 * @param p4kValueOrigin the strictest origin of the source's values (REQ-P4K-085)
 */
@Embeddable
public record BlueprintPoolRewardSource(
    @Column(name = "generator_guid") @Nullable UUID generatorGuid,
    @Column(name = "generator_record_path", columnDefinition = "TEXT") @Nullable
        String generatorRecordPath,
    @Column(name = "contract_id") @Nullable UUID contractId,
    @Column(name = "title", columnDefinition = "TEXT") @Nullable @GameText String title,
    @Column(name = "title_de", columnDefinition = "TEXT") @Nullable @GameText String titleDe,
    @Column(name = "chance") @Nullable Double chance,
    @With @Enumerated(EnumType.STRING) @Column(name = "p4k_value_origin", length = 16) @Nullable
        P4kValueOrigin p4kValueOrigin) {}
