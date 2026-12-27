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

package de.greluc.krt.profit.basetool.backend.sharing.internal;

import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import java.security.SecureRandom;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Draws share codes of about 50 random bits, so that no code can be guessed (REQ-TRADE-088). */
@Component
class ShareCodeGenerator {

  private final SecureRandom random = new SecureRandom();

  /**
   * Draws a code; whether it was handed out before is not checked.
   *
   * @return the code
   */
  @NotNull
  ShareCode draw() {
    StringBuilder code = new StringBuilder(ShareCode.LENGTH);
    for (int position = 0; position < ShareCode.LENGTH; position++) {
      code.append(ShareCode.ALPHABET.charAt(random.nextInt(ShareCode.ALPHABET.length())));
    }
    return new ShareCode(code.toString());
  }
}
