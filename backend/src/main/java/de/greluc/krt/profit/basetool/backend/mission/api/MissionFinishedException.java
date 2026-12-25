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

package de.greluc.krt.profit.basetool.backend.mission.api;

import de.greluc.krt.profit.basetool.backend.kernel.DomainProblem;
import org.springframework.http.HttpStatus;

/** Refuses a change a completed or cancelled mission no longer takes. */
public final class MissionFinishedException extends DomainProblem {

  /** Signals that the mission is finished. */
  public MissionFinishedException() {
    super("The mission is completed or cancelled");
  }

  @Override
  public HttpStatus status() {
    return MissionProblemCode.MISSION_FINISHED.status();
  }

  @Override
  public String code() {
    return MissionProblemCode.MISSION_FINISHED.code();
  }

  @Override
  public String logLabel() {
    return "Mission finished";
  }
}
