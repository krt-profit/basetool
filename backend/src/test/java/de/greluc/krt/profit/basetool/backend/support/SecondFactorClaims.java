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

package de.greluc.krt.profit.basetool.backend.support;

import de.greluc.krt.profit.basetool.backend.scope.api.CustomJwtGrantedAuthoritiesConverter;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

/**
 * The claim a token carries after a sign-in that passed the OTP step, for tests that run tokens
 * through the real {@link CustomJwtGrantedAuthoritiesConverter}, which grants the stored Admin role
 * only with it (REQ-SEC-082).
 */
public final class SecondFactorClaims {

  /** Not instantiable. */
  private SecondFactorClaims() {}

  /**
   * Adds {@code amr: ["otp"]} to the claims of a token under construction; pass it to {@code
   * Jwt.Builder#claims}.
   *
   * @param claims the token's claims, changed in place
   */
  public static void attest(@NotNull Map<String, Object> claims) {
    claims.put(
        CustomJwtGrantedAuthoritiesConverter.AUTHENTICATION_METHODS_CLAIM,
        List.of(CustomJwtGrantedAuthoritiesConverter.SECOND_FACTOR_METHOD));
  }
}
