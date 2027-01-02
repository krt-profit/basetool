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

import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponAmmunitionRole;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponBurst;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponCharge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFalloff;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponHeat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponModeDetails;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponPenetration;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequence;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Builds a weapon's base values per fire mode and ammunition from {@code
 * projections.weaponCombatBases} (REQ-P4K-030, ADR-0449). A row of model {@code nominalBullet} or
 * {@code burst} carries values; a burst's fire rate is the rate within the burst. A row of model
 * {@code beam} carries none of its own: its damage per second and damage ranges are those of the
 * beam node it names in {@code configurations.weaponActions}. A mode lists one entry per ammunition
 * its rows fire, the primary one first; identical rows of one ammunition are one entry, and those
 * of a parallel mode fire together, so their projectiles and beams add up. A charged mode lists the
 * shot its {@code charge} row links at full charge: the damage times the maximum charge multiplier,
 * without a fire rate. A mode without values lists one entry without values; a weapon none of whose
 * modes states a value lists none.
 */
final class P4kReducedWeaponModes {

  /** The model of a row whose action fires one shot per discharge, single or rapid. */
  private static final String SINGLE_SHOT = "nominalBullet";

  /** The model of a burst's row, which also states the burst's timing. */
  private static final String BURST = "burst";

  /** The models of a combat base that carry values, with the same fields. */
  private static final Set<String> VALUED = Set.of(SINGLE_SHOT, BURST);

  /** The field of a burst and of a charge holding its cooldown in seconds. */
  private static final String COOLDOWN = "cooldownTime";

  /** The models of a combat base that state no value. */
  private static final Set<String> VALUELESS =
      Set.of(
          "conditional",
          "unsupportedAction",
          "unsupportedProjectile",
          "actionUnavailable",
          "ammoSelectionUnavailable",
          "ammoDefinitionUnavailable",
          "projectileUnavailable");

  /** The model of a beam mode's row, whose value sits on the beam node it names. */
  private static final String BEAM = "beam";

  /** The field of a combat base and of a weapon action row naming the weapon component. */
  private static final String COMPONENT = "componentOrdinal";

  /** The model of a charged mode's root, which links the shot it charges. */
  private static final String CHARGE = "charge";

  /** The ammunition selection that declares the weapon's primary ammunition. */
  private static final String DECLARED_PRIMARY = "declaredPrimary";

  /** The ammunition roles a selection names. */
  private static final Map<String, WeaponAmmunitionRole> ROLES =
      Map.of("primary", WeaponAmmunitionRole.PRIMARY, "secondary", WeaponAmmunitionRole.SECONDARY);

  /** Orders entries of one mode by role: primary, secondary, then without a role. */
  private static final Comparator<Entry> BY_ROLE =
      Comparator.comparing(Entry::role, Comparator.nullsLast(Comparator.naturalOrder()));

  /** The penetration of a projectile that states none. */
  private static final WeaponPenetration NO_PENETRATION =
      new WeaponPenetration(null, null, null, null);

  /** The falloff of a projectile that keeps its damage. */
  private static final WeaponFalloff NO_FALLOFF = new WeaponFalloff(null, null, null);

  /** The field of a combat base holding its model. */
  private static final String MODEL = "model";

  /** The field of a model naming it. */
  private static final String TYPE = "type";

  /** The field of a combat base and of a charge naming the action it describes or links. */
  private static final String ACTION = "actionSourceValueOrdinal";

  private final Map<String, List<Base>> bases = new HashMap<>();
  private final Map<String, List<Charge>> charges = new HashMap<>();
  private final Map<String, Map<String, WeaponAmmunitionRole>> roles = new HashMap<>();
  private final Map<String, Map<ActionNode, P4kItemStats.Beam>> beamValues = new HashMap<>();
  private final Map<String, Map<ActionNode, WeaponHeat>> heats = new HashMap<>();
  private final Map<Long, Ballistics> ballistics = new HashMap<>();
  private final Map<String, Map<Shot, WeaponSequence>> sequences = new HashMap<>();
  private final Map<String, Set<String>> unreadSequences = new HashMap<>();

  /**
   * One combat base row of a {@link #VALUED} model or of model {@link #BEAM}.
   *
   * @param modeIndex the fire mode's slot
   * @param node the action the row describes, or {@code null}
   * @param ammunition the record index of the ammunition, or {@code null}
   * @param beam whether the row takes its values from its node instead of stating its own
   * @param singleShot whether the row is of model {@link #SINGLE_SHOT}
   * @param values the row's values; a beam row holds {@link Values#NONE} until {@link #resolved}
   *     gives it its node's values
   * @param details what the row states besides its values
   */
  private record Base(
      int modeIndex,
      @Nullable ActionNode node,
      @Nullable Long ammunition,
      boolean beam,
      boolean singleShot,
      @NotNull Values values,
      @NotNull WeaponModeDetails details) {

    /**
     * Names the row's action within the weapon.
     *
     * @return the action's source ordinal, or {@code null}
     */
    @Nullable
    private String action() {
      return node == null ? null : node.action();
    }
  }

  /**
   * An action node of a weapon, as a combat base row names it.
   *
   * @param component the ordinal of the weapon component holding the node, or {@code null}
   * @param action the node's source ordinal
   */
  private record ActionNode(@Nullable Integer component, @NotNull String action) {}

  /**
   * An action a fire mode fires.
   *
   * @param modeIndex the fire mode's slot
   * @param node the action
   */
  private record Shot(int modeIndex, @NotNull ActionNode node) {}

  /**
   * What an ammunition states about its projectile's effect.
   *
   * @param penetration the penetration, or {@code null}
   * @param falloff the damage falloff, or {@code null}
   */
  private record Ballistics(
      @Nullable WeaponPenetration penetration, @Nullable WeaponFalloff falloff) {

    /** The effect of an ammunition the catalogue does not list. */
    private static final Ballistics NONE = new Ballistics(null, null);
  }

  /**
   * The {@code charge} row of a fire mode.
   *
   * @param modeIndex the fire mode's slot
   * @param shot the source ordinal of the action it charges, or {@code null}
   * @param values the charge's timing and its effect
   */
  private record Charge(int modeIndex, @Nullable String shot, @NotNull WeaponCharge values) {}

  /**
   * The values of one entry.
   *
   * @param pellets the projectiles per discharge, or {@code null}
   * @param damagePerPellet the damage of one projectile, or {@code null}
   * @param fireRate the discharges per minute, or {@code null}
   * @param flightDistance the metres a projectile flies, or {@code null}
   * @param beam the values of a beam, or {@code null}
   */
  private record Values(
      @Nullable Integer pellets,
      @Nullable Double damagePerPellet,
      @Nullable Double fireRate,
      @Nullable Double flightDistance,
      @Nullable P4kItemStats.Beam beam) {

    /** The values of a mode the catalogue states none for. */
    private static final Values NONE = new Values(null, null, null, null, null);

    /**
     * The values of a beam alone.
     *
     * @param beam the beam's values, or {@code null}
     * @return the values, {@link #NONE} when the beam states none
     */
    @NotNull
    private static Values beam(@Nullable P4kItemStats.Beam beam) {
      return new Values(null, null, null, null, beam);
    }

    /**
     * The values of this shot at full charge: the damage times the multiplier, without a fire rate,
     * which the charge time decides; the flight distance stays. A charged beam's values stay
     * unstated.
     *
     * @param multiplier the damage multiplier at full charge
     * @return the charged values
     */
    @NotNull
    private Values charged(double multiplier) {
      return new Values(
          pellets,
          damagePerPellet == null ? null : positive(damagePerPellet * multiplier),
          null,
          flightDistance,
          null);
    }

    /**
     * The values of {@code count} identical rows fired together: their projectiles and beams add
     * up, while the beams' damage ranges stay those of one.
     *
     * @param count the number of rows, at least one
     * @return the values with the summed projectile count and damage per second
     */
    @NotNull
    private Values times(int count) {
      Double perSecond = beam == null ? null : beam.damagePerSecond();
      return new Values(
          pellets == null ? null : pellets * count,
          damagePerPellet,
          fireRate,
          flightDistance,
          beam == null
              ? null
              : new P4kItemStats.Beam(
                  perSecond == null ? null : perSecond * count,
                  beam.fullDamageRange(),
                  beam.zeroDamageRange()));
    }
  }

  /**
   * One entry of a mode before its position is known.
   *
   * @param role the ammunition's role, or {@code null}
   * @param values the values
   * @param details what the entry states besides, without what its rows disagree on
   */
  private record Entry(
      @Nullable WeaponAmmunitionRole role,
      @NotNull Values values,
      @NotNull WeaponModeDetails details) {

    /** The entry of a mode without a row. */
    private static final Entry NONE = new Entry(null, Values.NONE, WeaponModeDetails.NONE);
  }

  /**
   * Whether a combat base names a model the Basetool does not know, whose values nobody can tell.
   *
   * @param row the row
   * @return {@code false} for a known model and for a row that names none
   */
  static boolean isModelUnknown(@NotNull JsonNode row) {
    String type = P4kReducedCells.text(P4kReducedCells.child(row.get(MODEL), TYPE));
    return type != null
        && !VALUED.contains(type)
        && !VALUELESS.contains(type)
        && !BEAM.equals(type)
        && !CHARGE.equals(type);
  }

  /**
   * Takes one row of {@code projections.weaponCombatBases}; a row without a mode, and one of
   * another model than a {@link #VALUED} one, {@link #BEAM} or {@link #CHARGE}, is dropped.
   *
   * @param owner the weapon's GUID
   * @param row the row
   */
  void acceptBase(@NotNull String owner, @NotNull JsonNode row) {
    Integer modeIndex = P4kReducedCells.integer(row.get("modeIndex"));
    JsonNode model = P4kReducedCells.value(row.get(MODEL));
    String type = P4kReducedCells.text(model.get(TYPE));
    if (modeIndex == null || type == null) {
      return;
    }
    JsonNode values = P4kReducedCells.value(model.get("values"));
    String action = P4kReducedCells.text(row.get(ACTION));
    ActionNode node =
        action == null ? null : new ActionNode(P4kReducedCells.integer(row.get(COMPONENT)), action);
    Long ammunition = P4kReducedCells.whole(row.get("ammunitionRecordIndex"));
    if (CHARGE.equals(type)) {
      charges
          .computeIfAbsent(owner, _ -> new ArrayList<>())
          .add(new Charge(modeIndex, P4kReducedCells.text(values.get(ACTION)), charge(values)));
    } else if (BEAM.equals(type)) {
      addBase(
          owner,
          new Base(modeIndex, node, ammunition, true, false, Values.NONE, WeaponModeDetails.NONE));
    } else if (VALUED.contains(type)) {
      addBase(
          owner,
          new Base(
              modeIndex,
              node,
              ammunition,
              false,
              SINGLE_SHOT.equals(type),
              values(values),
              details(type, values)));
    }
  }

  /**
   * Adds one combat base row of a weapon in stored order.
   *
   * @param owner the weapon's GUID
   * @param base the row
   */
  private void addBase(@NotNull String owner, @NotNull Base base) {
    bases.computeIfAbsent(owner, _ -> new ArrayList<>()).add(base);
  }

  /**
   * Takes the beams and heats of the nodes and the sequence steps of the fire modes of one row of
   * {@code configurations.weaponActions}; of two nodes with the same component and ordinal, the
   * first counts.
   *
   * @param owner the weapon's GUID
   * @param row the row
   */
  void acceptActions(@NotNull String owner, @NotNull JsonNode row) {
    Integer component = P4kReducedCells.integer(row.get(COMPONENT));
    addNodes(beamValues, owner, component, P4kReducedWeaponActions.beams(row));
    addNodes(heats, owner, component, P4kReducedWeaponActions.heats(row));
    P4kReducedWeaponSequences.Read read = P4kReducedWeaponSequences.read(row);
    Map<Shot, WeaponSequence> shots = sequences.computeIfAbsent(owner, _ -> new HashMap<>());
    read.steps()
        .forEach((shot, steps) ->
            shots.putIfAbsent(
                new Shot(shot.modeIndex(), new ActionNode(component, shot.action())), steps));
    unreadSequences.computeIfAbsent(owner, _ -> new HashSet<>()).addAll(read.unreadable());
  }

  /**
   * Adds what the nodes of one weapon component state.
   *
   * @param all the values of every weapon's nodes
   * @param owner the weapon's GUID
   * @param component the component's ordinal, or {@code null}
   * @param read the component's values by the node's source ordinal
   * @param <V> the value type
   */
  private static <V> void addNodes(
      @NotNull Map<String, Map<ActionNode, V>> all,
      @NotNull String owner,
      @Nullable Integer component,
      @NotNull Map<String, V> read) {
    if (!read.isEmpty()) {
      Map<ActionNode, V> nodes = all.computeIfAbsent(owner, _ -> new HashMap<>());
      read.forEach((action, value) -> nodes.putIfAbsent(new ActionNode(component, action), value));
    }
  }

  /**
   * Takes the projectile's effect of one row of {@code definitions.ammoDefinitions}; the first row
   * of a record counts.
   *
   * @param index the ammunition's record index
   * @param row the row
   */
  void acceptAmmunition(long index, @NotNull JsonNode row) {
    JsonNode projectile =
        P4kReducedCells.field(
            P4kReducedCells.field(P4kReducedCells.value(row.get("projectileParams")), "kind"),
            "value");
    JsonNode penetration = P4kReducedCells.field(projectile, "penetrationParams");
    WeaponPenetration depth =
        new WeaponPenetration(
            P4kReducedCells.number(penetration.get("basePenetrationDistance")),
            P4kReducedCells.number(penetration.get("nearRadius")),
            P4kReducedCells.number(penetration.get("farRadius")),
            P4kReducedCells.number(
                P4kReducedCells.field(projectile, "pierceabilityParams")
                    .get("maxPenetrationThickness")));
    JsonNode drop = P4kReducedCells.field(projectile, "damageDropParams");
    WeaponFalloff falloff =
        new WeaponFalloff(
            statedDamage(drop.get("damageDropMinDistance")),
            statedDamage(drop.get("damageDropPerMeter")),
            statedDamage(drop.get("damageDropMinDamage")));
    ballistics.putIfAbsent(
        index,
        new Ballistics(
            NO_PENETRATION.equals(depth) ? null : depth,
            NO_FALLOFF.equals(falloff) ? null : falloff));
  }

  /**
   * Reads a damage object that states at least one type.
   *
   * @param node the object, or {@code null}
   * @return the damage, or {@code null} when it states no type
   */
  @Nullable
  private static DamageByType statedDamage(@Nullable JsonNode node) {
    DamageByType damage = P4kReducedWeaponActions.damage(node);
    return damage != null && damage.statesAny() ? damage : null;
  }

  /**
   * Lists the ammunition a weapon's modes fire.
   *
   * @param guid the weapon's GUID
   * @return the record indices of the ammunition, whether or not the catalogue lists it
   */
  @NotNull
  Set<Long> ammunition(@NotNull String guid) {
    return bases.getOrDefault(guid, List.of()).stream()
        .map(Base::ammunition)
        .filter(Objects::nonNull)
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Takes the role of one row of {@code projections.weaponProjectileAmmoSelections}; the first row
   * of an action counts.
   *
   * @param owner the weapon's GUID
   * @param row the row
   */
  void acceptSelection(@NotNull String owner, @NotNull JsonNode row) {
    String action = P4kReducedCells.text(row.get(ACTION));
    JsonNode selection = P4kReducedCells.value(row.get("selection"));
    String stated = P4kReducedCells.text(selection.get("role"));
    WeaponAmmunitionRole role =
        DECLARED_PRIMARY.equals(P4kReducedCells.text(selection.get("type")))
            ? WeaponAmmunitionRole.PRIMARY
            : stated == null ? null : ROLES.get(stated);
    if (action != null && role != null) {
      roles.computeIfAbsent(owner, _ -> new HashMap<>()).putIfAbsent(action, role);
    }
  }

  /**
   * Builds the entries of one weapon.
   *
   * @param guid the weapon's GUID
   * @param modeKinds the kind of each of the weapon's fire-mode slots, by slot
   * @param modeTools the tool values of the slots that state one, by slot; every entry of the slot
   *     carries them
   * @return the entries in list order, or {@code null} when no mode states a value
   */
  @Nullable
  List<P4kItemStats.FireMode> build(
      @NotNull String guid,
      @NotNull List<WeaponFireModeKind> modeKinds,
      @NotNull Map<Integer, P4kItemStats.Tool> modeTools) {
    List<P4kItemStats.FireMode> out = new ArrayList<>();
    boolean stated = false;
    for (int mode = 0; mode < modeKinds.size(); mode++) {
      WeaponFireModeKind kind = modeKinds.get(mode);
      P4kItemStats.Tool tool = modeTools.get(mode);
      stated |= tool != null;
      for (Entry entry : modeEntries(guid, mode, kind)) {
        Values values = entry.values();
        stated |= !Values.NONE.equals(values);
        out.add(
            new P4kItemStats.FireMode(
                mode,
                kind,
                entry.role(),
                values.pellets(),
                values.damagePerPellet(),
                values.fireRate(),
                values.beam(),
                tool,
                values.flightDistance(),
                WeaponModeDetails.NONE.equals(entry.details()) ? null : entry.details()));
      }
    }
    return stated ? List.copyOf(out) : null;
  }

  /**
   * Builds the entries of one mode of a weapon.
   *
   * @param guid the weapon's GUID
   * @param mode the mode's slot
   * @param kind the mode's kind
   * @return the entries, at least one
   */
  @NotNull
  private List<Entry> modeEntries(
      @NotNull String guid, int mode, @NotNull WeaponFireModeKind kind) {
    List<Base> rows =
        of(bases.getOrDefault(guid, List.of()), mode).stream()
            .map(row -> resolved(guid, row))
            .toList();
    Map<String, WeaponAmmunitionRole> actionRoles = roles.getOrDefault(guid, Map.of());
    return kind == WeaponFireModeKind.CHARGED
        ? charged(rows, chargeOf(charges.getOrDefault(guid, List.of()), mode), actionRoles)
        : entries(kind, rows, actionRoles);
  }

  /**
   * Builds the entries of a charged mode: those of the shot its charge links, at full charge.
   *
   * @param rows the mode's rows in stored order
   * @param charge the mode's charge, or {@code null}
   * @param actionRoles the ammunition role of each of the weapon's actions
   * @return the entries, at least one; one without values when the mode has no charge, the charge
   *     states no multiplier or the linked shot no values
   */
  @NotNull
  private static List<Entry> charged(
      @NotNull List<Base> rows,
      @Nullable Charge charge,
      @NotNull Map<String, WeaponAmmunitionRole> actionRoles) {
    if (charge == null) {
      return List.of(Entry.NONE);
    }
    Double multiplier = charge.values().damageMultiplier();
    String shot = charge.shot();
    if (multiplier == null || shot == null) {
      return List.of(
          new Entry(
              null,
              Values.NONE,
              new WeaponModeDetails(null, null, charge.values(), null, null, null, null)));
    }
    List<Base> shots = rows.stream().filter(row -> shot.equals(row.action())).toList();
    return entries(WeaponFireModeKind.CHARGED, shots, actionRoles).stream()
        .map(entry ->
            new Entry(
                entry.role(),
                entry.values().charged(multiplier),
                charged(entry.details(), charge.values(), multiplier)))
        .toList();
  }

  /**
   * Gives the details of a shot at full charge.
   *
   * @param shot the shot's details
   * @param charge the charge
   * @param multiplier the damage multiplier at full charge
   * @return the details with the multiplied damage and the charge
   */
  @NotNull
  private static WeaponModeDetails charged(
      @NotNull WeaponModeDetails shot, @NotNull WeaponCharge charge, double multiplier) {
    DamageByType damage = shot.damagePerPellet();
    return new WeaponModeDetails(
        damage == null ? null : damage.times(multiplier),
        shot.burst(),
        charge,
        shot.heat(),
        shot.penetration(),
        shot.falloff(),
        shot.sequence());
  }

  /**
   * Builds the entries of one mode from its rows.
   *
   * @param kind the mode's kind
   * @param rows the mode's rows in stored order
   * @param actionRoles the ammunition role of each of the weapon's actions
   * @return the entries, at least one
   */
  @NotNull
  private static List<Entry> entries(
      @NotNull WeaponFireModeKind kind,
      @NotNull List<Base> rows,
      @NotNull Map<String, WeaponAmmunitionRole> actionRoles) {
    if (rows.isEmpty()) {
      return new ArrayList<>(List.of(Entry.NONE));
    }
    Map<Long, List<Base>> byAmmunition = new LinkedHashMap<>();
    rows.forEach(
        row -> byAmmunition.computeIfAbsent(row.ammunition(), _ -> new ArrayList<>()).add(row));
    List<Entry> out = new ArrayList<>();
    for (List<Base> group : byAmmunition.values()) {
      WeaponAmmunitionRole role =
          group.stream()
              .map(row -> row.action() == null ? null : actionRoles.get(row.action()))
              .filter(Objects::nonNull)
              .findFirst()
              .orElse(null);
      Map<Values, WeaponModeDetails> distinct = new LinkedHashMap<>();
      group.forEach(
          row -> distinct.merge(row.values(), row.details(), P4kReducedWeaponModes::agreed));
      int together = kind == WeaponFireModeKind.PARALLEL && distinct.size() == 1 ? group.size() : 1;
      distinct.forEach(
          (values, details) -> out.add(new Entry(role, values.times(together), details)));
    }
    out.sort(BY_ROLE);
    return out;
  }

  /**
   * Joins the details of two rows with the same values, which one entry stands for; it takes the
   * sequence steps of both.
   *
   * @param first the details of one row
   * @param second the details of the other
   * @return the details; one the rows disagree on is unknown
   */
  @NotNull
  private static WeaponModeDetails agreed(
      @NotNull WeaponModeDetails first, @NotNull WeaponModeDetails second) {
    return new WeaponModeDetails(
        agreed(first.damagePerPellet(), second.damagePerPellet()),
        agreed(first.burst(), second.burst()),
        agreed(first.charge(), second.charge()),
        agreedHeat(first.heat(), second.heat()),
        agreed(first.penetration(), second.penetration()),
        agreed(first.falloff(), second.falloff()),
        joined(first.sequence(), second.sequence()));
  }

  @Nullable
  private static <V> V agreed(@Nullable V first, @Nullable V second) {
    return Objects.equals(first, second) ? first : null;
  }

  @Nullable
  private static WeaponSequence joined(
      @Nullable WeaponSequence first, @Nullable WeaponSequence second) {
    return first == null || second == null ? null : first.and(second);
  }

  /**
   * Joins the heats of two rows value by value.
   *
   * @param first the heat of one row, or {@code null}
   * @param second the heat of the other, or {@code null}
   * @return the values both rows state alike, or {@code null} for none
   */
  @Nullable
  private static WeaponHeat agreedHeat(@Nullable WeaponHeat first, @Nullable WeaponHeat second) {
    if (first == null || second == null) {
      return null;
    }
    WeaponHeat heat =
        new WeaponHeat(
            agreed(first.heatPerShot(), second.heatPerShot()),
            agreed(first.spinUpTime(), second.spinUpTime()),
            agreed(first.spinDownTime(), second.spinDownTime()),
            agreed(first.fireDuringSpinUp(), second.fireDuringSpinUp()));
    return P4kReducedWeaponActions.NO_HEAT.equals(heat) ? null : heat;
  }

  /**
   * Finds the charge of one mode.
   *
   * @param charges the weapon's charges
   * @param mode the mode's slot
   * @return the mode's first charge, or {@code null} when it has none
   */
  @Nullable
  private static Charge chargeOf(@NotNull List<Charge> charges, int mode) {
    return charges.stream().filter(charge -> charge.modeIndex() == mode).findFirst().orElse(null);
  }

  /**
   * Gives a row what its action node and its ammunition state: a beam row the beam's values, every
   * row the heat of its node, the steps of its mode's sequence that fire it and the effect of its
   * projectile.
   *
   * @param guid the weapon's GUID
   * @param row the row
   * @return the completed row; the values of a beam row are unstated when its node states none
   */
  @NotNull
  private Base resolved(@NotNull String guid, @NotNull Base row) {
    Ballistics effect =
        row.ammunition() == null
            ? Ballistics.NONE
            : ballistics.getOrDefault(row.ammunition(), Ballistics.NONE);
    WeaponModeDetails own = row.details();
    return new Base(
        row.modeIndex(),
        row.node(),
        row.ammunition(),
        row.beam(),
        row.singleShot(),
        row.beam() ? Values.beam(ofNode(beamValues, guid, row)) : row.values(),
        new WeaponModeDetails(
            own.damagePerPellet(),
            own.burst(),
            own.charge(),
            ofNode(heats, guid, row),
            effect.penetration(),
            effect.falloff(),
            sequenceOf(guid, row)));
  }

  /**
   * Finds the steps of a row's fire mode that fire the row's action, each marked with whether that
   * is a single shot.
   *
   * @param guid the weapon's GUID
   * @param row the row
   * @return the steps, or {@code null} when the mode is no sequence or none of its steps fires the
   *     action itself
   */
  @Nullable
  private WeaponSequence sequenceOf(@NotNull String guid, @NotNull Base row) {
    ActionNode node = row.node();
    WeaponSequence sequence =
        node == null
            ? null
            : sequences.getOrDefault(guid, Map.of()).get(new Shot(row.modeIndex(), node));
    return sequence == null
        ? null
        : new WeaponSequence(
            sequence.mode(),
            sequence.length(),
            sequence.steps().stream().map(step -> step.withSingleShot(row.singleShot())).toList());
  }

  /**
   * Lists the values of a weapon's sequence steps the catalogue states in a form the import does
   * not know.
   *
   * @param guid the weapon's GUID
   * @return their paths
   */
  @NotNull
  Set<String> unreadSequences(@NotNull String guid) {
    return unreadSequences.getOrDefault(guid, Set.of());
  }

  /**
   * Finds what the node of a row states.
   *
   * @param all the values of every weapon's nodes
   * @param guid the weapon's GUID
   * @param row the row
   * @param <V> the value type
   * @return the value, or {@code null} when the row names no node or the node states none
   */
  @Nullable
  private static <V> V ofNode(
      @NotNull Map<String, Map<ActionNode, V>> all, @NotNull String guid, @NotNull Base row) {
    return row.node() == null ? null : all.getOrDefault(guid, Map.of()).get(row.node());
  }

  /**
   * Selects the rows of one mode.
   *
   * @param rows the weapon's rows
   * @param mode the mode's slot
   * @return the mode's rows in stored order
   */
  @NotNull
  private static List<Base> of(@NotNull List<Base> rows, int mode) {
    return rows.stream().filter(row -> row.modeIndex() == mode).toList();
  }

  /**
   * Reads the values of a {@code nominalBullet} or {@code burst} model, whose fields are the same.
   *
   * @param values the model's {@code values}
   * @return the values; a value that is absent, not positive or not finite is {@code null}
   */
  @NotNull
  private static Values values(@NotNull JsonNode values) {
    Integer pellets = P4kReducedCells.integer(values.get("projectilesPerDischarge"));
    return new Values(
        pellets == null || pellets <= 0 ? null : pellets,
        damagePerPellet(values),
        positive(P4kReducedCells.number(values.get("fireRateRpm"))),
        positive(P4kReducedCells.number(values.get("nominalFlightDistance"))),
        null);
  }

  /**
   * Reads the damage of one projectile: its six damage types summed, times the launcher's damage
   * multiplier.
   *
   * @param values the model's {@code values}
   * @return the damage, or {@code null} when a type is unstated or negative, no multiplier is
   *     stated, or it is not positive
   */
  @Nullable
  private static Double damagePerPellet(@NotNull JsonNode values) {
    DamageByType damage = perProjectile(values);
    Double multiplier = launcherMultiplier(values);
    Double total = damage == null ? null : damage.total();
    return multiplier == null || total == null ? null : positive(total * multiplier);
  }

  /**
   * Reads the details of a {@link #VALUED} model.
   *
   * @param type the model's type
   * @param values the model's {@code values}
   * @return the damage per damage type and, of a burst, its timing
   */
  @NotNull
  private static WeaponModeDetails details(@NotNull String type, @NotNull JsonNode values) {
    WeaponBurst burst = null;
    if (BURST.equals(type)) {
      Integer shotCount = P4kReducedCells.integer(values.get("shotCount"));
      Double cooldown = P4kReducedCells.number(values.get(COOLDOWN));
      burst = shotCount == null && cooldown == null ? null : new WeaponBurst(shotCount, cooldown);
    }
    return new WeaponModeDetails(damageByType(values), burst, null, null, null, null, null);
  }

  /**
   * Reads the values of a {@link #CHARGE} model.
   *
   * @param values the model's {@code values}
   * @return the timing and effect
   */
  @NotNull
  private static WeaponCharge charge(@NotNull JsonNode values) {
    return new WeaponCharge(
        P4kReducedCells.number(values.get("chargeTime")),
        P4kReducedCells.number(values.get(COOLDOWN)),
        P4kReducedCells.bool(values.get("interpolateChargeBonus")),
        P4kReducedCells.bool(values.get("fireOnlyOnFullCharge")),
        P4kReducedCells.number(
            P4kReducedCells.field(
                P4kReducedCells.field(values, "maxChargeModifier"), "damageMultiplier")));
  }

  /**
   * Reads the damage of one projectile per damage type, times the launcher's damage multiplier.
   *
   * @param values the model's {@code values}
   * @return the damage, or {@code null} when a type is unstated or negative, or no multiplier is
   *     stated
   */
  @Nullable
  private static DamageByType damageByType(@NotNull JsonNode values) {
    DamageByType damage = perProjectile(values);
    Double multiplier = launcherMultiplier(values);
    return multiplier == null || damage == null || damage.total() == null
        ? null
        : damage.times(multiplier);
  }

  @Nullable
  private static DamageByType perProjectile(@NotNull JsonNode values) {
    return P4kReducedWeaponActions.damage(
        P4kReducedCells.field(P4kReducedCells.value(values.get("damage")), "perProjectile"));
  }

  @Nullable
  private static Double launcherMultiplier(@NotNull JsonNode values) {
    return P4kReducedCells.number(values.get("launcherDamageMultiplier"));
  }

  /**
   * Keeps a positive value.
   *
   * @param value the value, or {@code null}
   * @return the value, or {@code null} when it is absent or not positive
   */
  @Nullable
  private static Double positive(@Nullable Double value) {
    return value == null || value <= 0 ? null : value;
  }
}
