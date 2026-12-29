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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import static de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintVariantFamilyResolver.MAGAZINE_KEY_PREFIX;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionMarkersDto;
import de.greluc.krt.profit.basetool.technical.StringNormalization;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * A page of blueprint products to annotate with their recipes' corrections.
 *
 * @param productKeys the overview's variant family keys or individual product GUIDs
 */
public record BlueprintProductCorrectionsRequest(
    @jakarta.validation.constraints.NotNull
        @Size(min = 1, max = CatalogueCorrectionMarkersDto.MAX_RECORDS)
        @JsonDeserialize(contentUsing = ProductKeyReader.class)
        List<@NotBlank @Pattern(regexp = KEY_PATTERN) String> productKeys) {

  /** Only the magazine prefix may precede the 1–255 Unicode code points of a trimmed name. */
  private static final String KEY_PATTERN =
      "^(?:" + MAGAZINE_KEY_PREFIX + ")?(?! )[\\s\\S]{1,255}$";

  /** Preserves the magazine discriminator while applying inbound normalization to the name. */
  static final class ProductKeyReader extends ValueDeserializer<String> {

    @Override
    @Nullable
    public String deserialize(@NotNull JsonParser parser, @NotNull DeserializationContext context) {
      if (!parser.hasToken(JsonToken.VALUE_STRING)) {
        return String.class.cast(context.handleUnexpectedToken(String.class, parser));
      }
      return StringNormalization.normalizePrefixedKey(parser.getString(), MAGAZINE_KEY_PREFIX);
    }
  }
}
