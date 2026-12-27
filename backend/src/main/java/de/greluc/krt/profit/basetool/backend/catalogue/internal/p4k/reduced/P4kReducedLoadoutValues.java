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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoGridValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.FlightValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MissileValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PilotControlValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceOutputValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SignatureValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.UnstatedDrawValues;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kComponentValue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemLoadoutValues;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.databind.JsonNode;

/** Reads the values of an item a ship loadout adds up (REQ-P4K-119) from its components. */
final class P4kReducedLoadoutValues {

  /** The explosive components of missiles and torpedoes. */
  static final String EXPLOSIVES = "configurations.explosives";

  /** The selection p4kx gives the explosives: every one of an exported missile. */
  static final String EXPLOSIVES_SELECTION = "missileItems";

  /** The explosive components of bombs. */
  static final String BOMBS = "configurations.bombs";

  /** The selection p4kx gives the bombs: every one of an exported bomb. */
  static final String BOMBS_SELECTION = "bombItems";

  /** The flight control components. */
  static final String FLIGHT_CONTROL = "configurations.ifcs";

  /** The turret components. */
  static final String TURRETS = "configurations.turretHealth";

  /** The datasets only this part reads. */
  @Unmodifiable static final Set<String> PATHS = Set.of(EXPLOSIVES, BOMBS, FLIGHT_CONTROL, TURRETS);

  /** The explosive configuration of a missile or torpedo. */
  private static final String MISSILE = "missile";

  /** The explosive configuration of a bomb. */
  private static final String BOMB = "bomb";

  /** The damage payload that states one amount per damage type. */
  private static final String DAMAGE_INFO = "info";

  /** The field of a state's signature holding the electromagnetic one. */
  private static final String ELECTROMAGNETIC = "EMSignature";

  /** The field of a state's signature holding the infrared one. */
  private static final String INFRARED = "IRSignature";

  /** The field of a flight controller holding its rotation rates per axis. */
  private static final String ANGULAR_VELOCITY = "maxAngularVelocity";

  /** The limits of a flight controller that states none. */
  private static final FlightValues NO_LIMITS =
      new FlightValues(null, null, null, null, null, null, null);

  /** The field of an explosive holding its tagged configuration. */
  private static final String CONFIGURATION = "configuration";

  /** The field of a tagged union holding its type. */
  private static final String TYPE = "type";

  /** The field of a tagged union holding its payload. */
  private static final String VALUE = "value";

  /** The field of a missile or bomb holding its explosion. */
  private static final String EXPLOSION = "explosionParams";

  /** The field of an explosion holding its damage. */
  private static final String DAMAGE = "damage";

  private final P4kReducedComponents<P4kComponentValue<MissileValues>> missiles =
      new P4kReducedComponents<>();
  private final P4kReducedComponents<P4kComponentValue<ResourceOutputValues>> outputs =
      new P4kReducedComponents<>();

  private final P4kReducedComponents<P4kComponentValue<SignatureValues>> signatures =
      new P4kReducedComponents<>();

  private final P4kReducedComponents<P4kComponentValue<FlightValues>> flight =
      new P4kReducedComponents<>();

  private final P4kReducedComponents<P4kComponentValue<PilotControlValues>> pilotControls =
      new P4kReducedComponents<>();

  private final P4kReducedComponents<P4kComponentValue<UnstatedDrawValues>> unstatedDraws =
      new P4kReducedComponents<>();

  /**
   * Takes one component row.
   *
   * @param path one of {@link #PATHS} or the resource components
   * @param row the row
   * @throws IllegalArgumentException when this part does not read the dataset
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    switch (path) {
      case EXPLOSIVES -> missiles.accept(row, explosion(row, MISSILE));
      case BOMBS -> missiles.accept(row, explosion(row, BOMB));
      case TURRETS -> pilotControls.accept(row, pilotControl(row));
      case FLIGHT_CONTROL -> flight.accept(row, flight(row));
      case P4kReducedItemStats.Paths.RESOURCE_COMPONENTS -> {
        outputs.accept(row, output(row));
        signatures.accept(row, signature(row));
        unstatedDraws.accept(row, unstatedDraw(row));
      }
      default -> throw new IllegalArgumentException("Not a loadout value dataset: " + path);
    }
  }

  /**
   * Returns the values of one item.
   *
   * @param guid the item's GUID
   * @param cargoGrid what the item holds as a cargo grid, or {@code null}
   * @return the values
   */
  @NotNull
  P4kItemLoadoutValues of(
      @NotNull String guid, @Nullable P4kComponentValue<CargoGridValues> cargoGrid) {
    return new P4kItemLoadoutValues(
        cargoGrid,
        missiles.of(guid),
        outputs.of(guid),
        signatures.of(guid),
        flight.of(guid),
        pilotControls.of(guid),
        unstatedDraws.of(guid));
  }

  /**
   * Reads the explosion of a missile or bomb; an explosive of another known kind states none.
   *
   * @param row the row of {@link #EXPLOSIVES} or {@link #BOMBS}
   * @param kind the configuration type the dataset is read for
   * @return the damage and radii; a damage payload that states no amount per type and an unknown
   *     kind of explosive are unreadable
   */
  @NotNull
  private static P4kComponentValue<MissileValues> explosion(
      @NotNull JsonNode row, @NotNull String kind) {
    P4kReducedFields fields = new P4kReducedFields(row);
    String stated = fields.text(CONFIGURATION, TYPE);
    if (!kind.equals(stated)) {
      if (stated != null && !P4kReducedWords.EXPLOSIVES.contains(stated)) {
        fields.refuse(CONFIGURATION, TYPE);
      }
      return fields.reading(null);
    }
    String payload = fields.text(CONFIGURATION, VALUE, EXPLOSION, DAMAGE, TYPE);
    DamageByType damage = null;
    if (DAMAGE_INFO.equals(payload)) {
      damage = fields.damage(CONFIGURATION, VALUE, EXPLOSION, DAMAGE, VALUE);
    } else if (payload != null) {
      fields.refuse(CONFIGURATION, VALUE, EXPLOSION, DAMAGE);
    }
    Double minRadius = fields.number(CONFIGURATION, VALUE, EXPLOSION, "minRadius");
    Double maxRadius = fields.number(CONFIGURATION, VALUE, EXPLOSION, "maxRadius");
    return fields.reading(
        P4kReducedFields.anyStated(damage, minRadius, maxRadius)
            ? new MissileValues(damage, minRadius, maxRadius)
            : null);
  }

  /**
   * Reads what a resource component generates.
   *
   * @param row the {@code configurations.resourceComponents} row
   * @return the first power and the first coolant flow with their units; unreadable when a cell
   *     that tells which flow is the first one is
   */
  @NotNull
  private static P4kComponentValue<ResourceOutputValues> output(@NotNull JsonNode row) {
    Set<String> unreadable = new HashSet<>(P4kReducedFlowFacts.unreadGeneration(row));
    Flow power = flow(row, "Power", unreadable);
    Flow coolant = flow(row, "Coolant", unreadable);
    return new P4kComponentValue<>(
        power == null && coolant == null
            ? null
            : new ResourceOutputValues(
                power == null ? null : power.amount(),
                power == null ? null : power.unit().getUnit(),
                coolant == null ? null : coolant.amount(),
                coolant == null ? null : coolant.unit().getUnit()),
        origin(power).and(origin(coolant)),
        unreadable);
  }

  @NotNull
  private static P4kValueOrigin origin(@Nullable Flow flow) {
    return flow == null ? P4kValueOrigin.UNENCRYPTED : flow.origin();
  }

  /**
   * Reads the signature of a resource component; of several states of one name the first counts.
   *
   * @param row the {@code configurations.resourceComponents} row
   * @return the nominal signatures while online and while travelling; unreadable when the states
   *     cannot be told apart
   */
  @NotNull
  private static P4kComponentValue<SignatureValues> signature(@NotNull JsonNode row) {
    Set<String> unreadStates = P4kReducedFlowFacts.unreadStates(row);
    if (!unreadStates.isEmpty()) {
      return new P4kComponentValue<>(null, P4kValueOrigin.ENCRYPTED, unreadStates);
    }
    P4kReducedFields fields = new P4kReducedFields(row);
    List<JsonNode> states = P4kReducedCells.list(row.get(P4kReducedFlowFacts.STATES));
    Integer online = place(states, P4kReducedFlowFacts.ONLINE);
    Integer travelling = place(states, P4kReducedFlowFacts.TRAVELLING);
    Double onlineEm = nominal(fields, online, ELECTROMAGNETIC);
    Double onlineIr = nominal(fields, online, INFRARED);
    Double travellingEm = nominal(fields, travelling, ELECTROMAGNETIC);
    Double travellingIr = nominal(fields, travelling, INFRARED);
    return fields.reading(
        P4kReducedFields.anyStated(onlineEm, onlineIr, travellingEm, travellingIr)
            ? new SignatureValues(onlineEm, onlineIr, travellingEm, travellingIr)
            : null);
  }

  /**
   * Reads the limits of a flight controller.
   *
   * @param row the {@code configurations.ifcs} row
   * @return the speed and rotation limits
   */
  @NotNull
  private static P4kComponentValue<FlightValues> flight(@NotNull JsonNode row) {
    P4kReducedFields fields = new P4kReducedFields(row);
    FlightValues limits =
        new FlightValues(
            fields.number("scmSpeed"),
            fields.number("maxSpeed"),
            fields.number("boostSpeedForward"),
            fields.number("boostSpeedBackward"),
            fields.number(ANGULAR_VELOCITY, "x"),
            fields.number(ANGULAR_VELOCITY, "y"),
            fields.number(ANGULAR_VELOCITY, "z"));
    return fields.reading(NO_LIMITS.equals(limits) ? null : limits);
  }

  /**
   * Reads who fires a turret.
   *
   * @param row the {@code configurations.turretHealth} row
   * @return whether the pilot can fire it, no value for a turret that does not say
   */
  @NotNull
  private static P4kComponentValue<PilotControlValues> pilotControl(@NotNull JsonNode row) {
    P4kReducedFields fields = new P4kReducedFields(row);
    Boolean vehiclePilot = fields.flag("allowVehiclePilot");
    return fields.reading(vehiclePilot == null ? null : new PilotControlValues(vehiclePilot));
  }

  /**
   * Reads which resources a component draws without a readable amount; one whose draws cannot be
   * told apart may draw both.
   *
   * @param row the {@code configurations.resourceComponents} row
   * @return the resources, neither for a component that states each draw or draws nothing, with the
   *     fields of its draws that cannot be read
   */
  @NotNull
  private static P4kComponentValue<UnstatedDrawValues> unstatedDraw(@NotNull JsonNode row) {
    boolean power = P4kReducedFlowFacts.drawsUnstated(row, P4kReducedFlowFacts.POWER);
    boolean coolant = P4kReducedFlowFacts.drawsUnstated(row, P4kReducedFlowFacts.COOLANT);
    return new P4kComponentValue<>(
        new UnstatedDrawValues(power, coolant),
        P4kReducedCells.origin(row.get(P4kReducedFlowFacts.STATES)),
        P4kReducedFlowFacts.unreadDraws(row));
  }

  /**
   * Finds the place of a state.
   *
   * @param states the component's states
   * @param name the state's name
   * @return the place of the first state of the name, or {@code null} when there is none
   */
  @Nullable
  private static Integer place(@NotNull List<JsonNode> states, @NotNull String name) {
    for (int place = 0; place < states.size(); place++) {
      if (name.equals(P4kReducedCells.text(P4kReducedCells.child(states.get(place), "name")))) {
        return place;
      }
    }
    return null;
  }

  @Nullable
  private static Double nominal(
      @NotNull P4kReducedFields fields, @Nullable Integer state, @NotNull String kind) {
    return state == null
        ? null
        : fields.number(
            P4kFieldPath.of(P4kReducedFlowFacts.STATES)
                .at(state)
                .then("signatureParams", kind, "nominalSignature"));
  }

  /**
   * Reads the first generation flow of one resource.
   *
   * @param row the resource component row
   * @param resource the resource
   * @param unreadable receives {@code generation.<resource>} for a flow in an unknown unit or
   *     without a finite amount
   * @return the flow, or {@code null} when there is none or it cannot be read
   */
  @Nullable
  private static Flow flow(
      @NotNull JsonNode row, @NotNull String resource, @NotNull Set<String> unreadable) {
    JsonNode cell = P4kReducedFlowFacts.generated(row, resource);
    if (cell == null || P4kReducedCells.isUnstated(cell)) {
      return null;
    }
    P4kReducedFlowUnit unit = P4kReducedFlowUnit.of(cell);
    Double amount =
        unit == null ? null : P4kReducedCells.number(P4kReducedCells.child(cell, unit.getAmount()));
    if (unit == null || amount == null) {
      unreadable.add("generation." + resource);
      return null;
    }
    return new Flow(amount, unit, P4kReducedCells.strictest(cell));
  }

  /**
   * One generation flow.
   *
   * @param amount the amount per second
   * @param unit the amount's unit
   * @param origin the strictest origin of the amount's cells
   */
  private record Flow(
      double amount, @NotNull P4kReducedFlowUnit unit, @NotNull P4kValueOrigin origin) {}
}
