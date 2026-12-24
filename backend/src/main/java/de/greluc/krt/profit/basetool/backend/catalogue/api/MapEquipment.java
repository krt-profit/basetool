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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

/**
 * The equipment of a place, in the order a member reads it (REQ-MAP-016). A member can filter the
 * starmap by it (REQ-MAP-023).
 */
public enum MapEquipment {

  /** A refinery that takes refinery orders (REQ-REFINERY-020). */
  REFINERY,

  /** A hospital. */
  HOSPITAL,

  /** A clinic. */
  CLINIC,

  /** Refuelling. */
  REFUEL,

  /** Repairs. */
  REPAIR,

  /** The services at a landing pad, which the game names as one. */
  VEHICLE_SERVICES,

  /** A freight elevator. */
  FREIGHT_ELEVATOR,

  /** A loading dock. */
  LOADING_DOCK,

  /** A small hangar. */
  HANGAR_S,

  /** A medium hangar. */
  HANGAR_M,

  /** A large hangar. */
  HANGAR_L,

  /** An extra large hangar. */
  HANGAR_XL,

  /** A small landing pad. */
  LANDING_PAD_S,

  /** A medium landing pad. */
  LANDING_PAD_M,

  /** A large landing pad. */
  LANDING_PAD_L,

  /** An extra large landing pad. */
  LANDING_PAD_XL,

  /** A docking port. */
  DOCKING,

  /** A garage for ground vehicles. */
  GARAGE,

  /** A dealer of ships and vehicles. */
  VEHICLE_DEALER,

  /** A rental of ships and vehicles. */
  VEHICLE_RENTAL,

  /** A shop for ship components and weapons. */
  SHIP_ITEMS,

  /** A shop for personal weapons. */
  WEAPONS,

  /** A shop for armour. */
  ARMOR,

  /** A shop for clothing. */
  CLOTHING,

  /** Food and drinks. */
  FOOD_COURT,

  /** The career board of the Academy of Sciences. */
  ACADEMY_OF_SCIENCES,

  /** The career board of the Interstellar Transport Guild. */
  INTERSTELLAR_TRANSPORT_GUILD,

  /** The career board of the Mercenary Guild. */
  MERCENARY_GUILD,

  /** The career board of the United Resource Workers. */
  UNITED_RESOURCE_WORKERS,

  /** A notice board. */
  NOTICE_BOARD,

  /** A place of a special event. */
  SPECIAL_EVENT
}
