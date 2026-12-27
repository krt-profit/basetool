import { krtI18nText } from '/js/kernel/krt-i18n.js';
import {
    estimatedMark,
    showMark,
} from '/js/personalinventory/personal-inventory-blueprint-evidence.js';
import {
    formatFactorPercent,
    formatStatNumber,
    statValueAt,
} from '/js/personalinventory/personal-inventory-blueprint-stats.js';

/** @typedef {ApiDto<'BlueprintWeaponModeDto'>} BpWeaponMode */

/** @typedef {ApiDto<'BlueprintMiningLaserDto'>} BpMiningLaser */

/** @typedef {'damage' | 'fireRate'} ModeStat */

/**
 * @typedef {object} ModeCell
 * @property {ModeStat} stat the value the cell shows
 * @property {number} base the entry's base value: the damage of one projectile, a beam's damage per
 *     second or the fire rate
 * @property {number} pellets the projectiles per discharge, 1 for a fire rate
 * @property {HTMLElement} out the value output, per projectile for a damage
 * @property {HTMLElement | null} perShotOut the damage per discharge, null for one projectile
 * @property {HTMLElement | null} mark the mark of an estimated change, null for an evidenced one
 */

/**
 * @typedef {object} WeaponModeLines
 * @property {HTMLElement} element the lines, one per entry
 * @property {(stat: ModeStat, factor: number | null | undefined, additive: boolean) => void} show
 *     writes one value of every entry at a modifier value
 */

/** SC Wiki property key of a weapon's damage stat, the key a recipe modifier names. */
const WEAPON_DAMAGE_KEY = 'weapon_damage';

/** SC Wiki property key of a weapon's fire-rate stat, the key a recipe modifier names. */
const WEAPON_FIRE_RATE_KEY = 'weapon_firerate';

/**
 * Names the fire-mode value a modifier scales.
 *
 * @param {string | null | undefined} propertyKey the modifier's property key
 * @returns {ModeStat | null} the value, null for a stat the fire-mode entries do not carry
 */
export function modeStatOf(propertyKey) {
    if (propertyKey === WEAPON_DAMAGE_KEY) {
        return 'damage';
    }
    if (propertyKey === WEAPON_FIRE_RATE_KEY) {
        return 'fireRate';
    }
    return null;
}

/**
 * Reads an entry's base value of one stat.
 *
 * @param {BpWeaponMode} mode the entry
 * @param {ModeStat} stat the value
 * @returns {number | null} the damage of one projectile or a beam's damage per second, or the fire
 *     rate; null when not stated
 */
function baseOf(mode, stat) {
    const value =
        stat === 'damage' ? (mode.damagePerPellet ?? mode.damagePerSecond) : mode.fireRate;
    return value ?? null;
}

/**
 * Names the chip of an entry's single value of one stat.
 *
 * @param {BpWeaponMode} mode the entry
 * @param {ModeStat} stat the value
 * @returns {string} the label key: the fire rate, a beam's damage per second or the damage
 */
function singleChipKey(mode, stat) {
    if (stat === 'fireRate') {
        return 'modeFireRate';
    }
    return mode.damagePerPellet == null && mode.damagePerSecond != null
        ? 'modeDamagePerSecond'
        : 'modeDamage';
}

/**
 * Whether any entry states the value, so the entries replace the stat's single base value.
 *
 * @param {BpWeaponMode[] | null | undefined} modes the weapon's entries
 * @param {ModeStat} stat the value
 * @returns {boolean} true when at least one entry states it
 */
export function modesStateValue(modes, stat) {
    return (modes || []).some((mode) => baseOf(mode, stat) != null);
}

/**
 * Whether the entries name more than one ammunition, so a line names its ammunition.
 *
 * @param {BpWeaponMode[]} modes the weapon's entries
 * @returns {boolean} true for more than one ammunition role, no role counting as one
 */
export function namesSeveralAmmunitions(modes) {
    return new Set(modes.map((mode) => mode.ammunitionRole ?? '')).size > 1;
}

/**
 * Reads a label of the recipe dictionary.
 *
 * @param {KrtI18nDict} dict the recipe's translations
 * @param {string} key the label's key
 * @returns {string} the label
 */
function label(dict, key) {
    return krtI18nText(dict[key], `krtBlueprintsRecipeI18n.${key}`);
}

/**
 * Names an entry's line: the mode's number from 1 and kind, its ammunition when the weapon fires
 * several, and its projectiles per discharge when more than one („Modus 1 · Bedingt ·
 * Primärmunition · 8 Projektile").
 *
 * @param {BpWeaponMode} mode the entry
 * @param {boolean} withRole whether the line names the ammunition
 * @param {KrtI18nDict} dict the recipe's translations
 * @returns {string} the line's key
 */
export function modeLineKey(mode, withRole, dict) {
    const parts = [
        `${label(dict, 'modeLabel')} ${(mode.modeIndex ?? 0) + 1}`,
        label(dict, `modeKind${mode.modeKind}`),
    ];
    if (withRole && mode.ammunitionRole) {
        parts.push(label(dict, `modeRole${mode.ammunitionRole}`));
    }
    if (mode.pellets != null && mode.pellets > 1) {
        parts.push(label(dict, 'modePellets').replace('{0}', String(mode.pellets)));
    }
    return parts.join(' · ');
}

/**
 * Formats a base value and its value at a modifier value as „46 → 50,6", both taken `times`
 * times: the damage of one projectile times the projectiles of a discharge is the damage per
 * discharge.
 *
 * @param {number} base the base value
 * @param {number | null | undefined} factor the modifier value at the chosen quality
 * @param {boolean} additive whether the modifier value is a summand
 * @param {number} times the multiplier of both sides
 * @param {string} lang a BCP 47 language tag such as `de` or `en`
 * @returns {string} the text, with „?" for the value when the modifier value is unknown
 */
export function formatModeRange(base, factor, additive, times, lang) {
    const at = statValueAt(base, factor, additive);
    const from = formatStatNumber(base * times, lang);
    const to = at == null ? '?' : formatStatNumber(at * times, lang);
    return `${from} → ${to}`;
}

/**
 * Appends a beam's damage ranges to its line, which do not change with quality: one chip when the
 * full damage reaches as far as the beam („Reichweite 10 m"), else one per stated range („Voller
 * Schaden bis 60 m", „Kein Schaden ab 180 m").
 *
 * @param {HTMLElement} line the line
 * @param {BpWeaponMode} mode the entry
 * @param {KrtI18nDict} dict the recipe's translations
 * @param {string} lang a BCP 47 language tag such as `de` or `en`
 * @returns {void}
 */
function appendDamageRanges(line, mode, dict, lang) {
    const full = mode.fullDamageRange ?? null;
    const zero = mode.zeroDamageRange ?? null;
    /** @type {[string, number | null][]} */
    const ranges =
        full != null && full === zero
            ? [['modeRange', full]]
            : [
                  ['modeFullDamageRange', full],
                  ['modeZeroDamageRange', zero],
              ];
    const title = label(dict, 'statSourceP4K');
    const unit = label(dict, 'statUnitMETER');
    ranges.forEach(([key, metres]) => {
        if (metres != null) {
            const out = appendChip(line, label(dict, key), title);
            out.textContent = `${formatStatNumber(metres, lang)} ${unit}`;
        }
    });
}

/**
 * Names the damage per second of an entry; for a sequence it is that of all its steps.
 *
 * @param {BpWeaponMode} mode the entry
 * @param {KrtI18nDict} dict the recipe's translations
 * @returns {string} the label
 */
export function nominalDpsLabel(mode, dict) {
    return label(dict, mode.modeKind === 'SEQUENCE' ? 'modeSequenceDps' : 'modeNominalDps');
}

/**
 * Appends a projectile entry's base alpha, theoretical damage per second and flight distance to
 * its line, as the p4kx weapon projection derives them before any quality applies („Alpha 46 ·
 * DPS 295,2 · Flugweite 600 m"); a damage per second that rests on an assumption carries the mark.
 *
 * @param {HTMLElement} line the line
 * @param {BpWeaponMode} mode the entry
 * @param {KrtI18nDict} dict the recipe's translations
 * @param {string} lang a BCP 47 language tag such as `de` or `en`
 * @returns {boolean} true when the entry states at least one of the values
 */
export function appendProjectileValues(line, mode, dict, lang) {
    const unit = label(dict, 'statUnitMETER');
    const dpsMark = estimatedMark(mode.nominalDpsAssumptions, dict);
    /** @type {[string, number | null | undefined, string | null, HTMLElement | null][]} */
    const values = [
        [label(dict, 'modeAlpha'), mode.alpha, null, null],
        [nominalDpsLabel(mode, dict), mode.nominalDps, null, dpsMark],
        [label(dict, 'modeFlightDistance'), mode.flightDistance, unit, null],
    ];
    const title = `${label(dict, 'modeBaseValue')} · ${label(dict, 'statSourceP4K')}`;
    let stated = false;
    values.forEach(([name, value, suffix, mark]) => {
        if (value != null) {
            const number = formatStatNumber(value, lang);
            appendChip(line, name, title, mark).textContent = suffix
                ? `${number} ${suffix}`
                : number;
            stated = true;
        }
    });
    return stated;
}
/**
 * Appends a tool beam's values to its line, which do not change with quality: a salvage or repair
 * beam's repair rates and material efficiency, a healing beam's dose rate, a gathering beam's
 * collection rate.
 *
 * @param {HTMLElement} line the line
 * @param {BpWeaponMode} mode the entry
 * @param {KrtI18nDict} dict the recipe's translations
 * @param {string} lang a BCP 47 language tag such as `de` or `en`
 * @returns {boolean} true when the entry states at least one tool value
 */
export function appendToolValues(line, mode, dict, lang) {
    const doseUnit = label(dict, 'modeDoseUnit');
    /** @type {[string, number | null | undefined, string | null][]} */
    const values = [
        ['modeHealthRepairRate', mode.healthRepairRate, null],
        ['modeDamageMapRepairRate', mode.damageMapRepairRate, null],
        ['modeMaterialEfficiency', mode.materialEfficiency, null],
        ['modeHealingDoseRate', mode.healingDoseRate, doseUnit],
        ['modeCollectionRate', mode.collectionRate, null],
    ];
    const title = label(dict, 'statSourceP4K');
    let stated = false;
    values.forEach(([key, value, unit]) => {
        if (value != null) {
            const number = formatStatNumber(value, lang);
            appendChip(line, label(dict, key), title).textContent = unit
                ? `${number} ${unit}`
                : number;
            stated = true;
        }
    });
    return stated;
}

/**
 * Formats a change in percent as the signed change it makes: `10` is „+10 %", `-30` „-30 %" and
 * `0` „±0 %".
 *
 * @param {number} percent the change in percent
 * @param {string} lang a BCP 47 language tag such as `de` or `en`
 * @returns {string} the signed percentage
 */
export function formatPercentChange(percent, lang) {
    return formatFactorPercent(1 + percent / 100, lang);
}

/**
 * Renders a mining laser's line, whose values do not change with quality: the share of full power
 * it can be throttled down to and each stated modifier as a signed change („Laser · Mindestleistung
 * 10 % · Instabilität +10 % · Widerstand -30 %").
 *
 * @param {BpMiningLaser} laser the laser's values
 * @param {KrtI18nDict} dict the recipe's translations
 * @param {string} lang a BCP 47 language tag such as `de` or `en`
 * @returns {HTMLElement | null} the line, null when the laser states no value
 */
export function renderMiningLaserLine(laser, dict, lang) {
    /** @type {[string, number | null | undefined][]} */
    const changes = [
        ['laserInstability', laser.instability],
        ['laserOptimalWindowSize', laser.optimalWindowSize],
        ['laserOptimalWindowRate', laser.optimalWindowRate],
        ['laserResistance', laser.resistance],
        ['laserShatterDamage', laser.shatterDamage],
        ['laserClusterFactor', laser.clusterFactor],
        ['laserCatastrophicWindowRate', laser.catastrophicWindowRate],
        ['laserInertMaterial', laser.inertMaterial],
    ];
    const throttle = laser.throttleMinimum ?? null;
    if (throttle == null && changes.every(([, value]) => value == null)) {
        return null;
    }
    const line = document.createElement('div');
    line.className = 'chip-line';
    const key = document.createElement('span');
    key.className = 'chip-line__key';
    key.textContent = label(dict, 'laserLine');
    line.appendChild(key);
    const title = label(dict, 'statSourceP4K');
    if (throttle != null) {
        appendChip(line, label(dict, 'laserThrottleMinimum'), title).textContent =
            `${formatStatNumber(throttle * 100, lang)} %`;
    }
    changes.forEach(([name, value]) => {
        if (value != null) {
            appendChip(line, label(dict, name), title).textContent = formatPercentChange(
                value,
                lang,
            );
        }
    });
    return line;
}

/**
 * Appends a data chip „label value" to a line.
 *
 * @param {HTMLElement} line the line
 * @param {string} name the chip's label
 * @param {string} title the chip's tooltip
 * @param {HTMLElement | null} [mark] the mark behind the value, none when left out
 * @returns {HTMLElement} the chip's value output
 */
function appendChip(line, name, title, mark = null) {
    const chip = document.createElement('span');
    chip.className = 'chip chip--data';
    chip.title = title;
    const strong = document.createElement('strong');
    strong.textContent = name;
    chip.appendChild(strong);
    chip.appendChild(document.createTextNode(' '));
    const out = document.createElement('output');
    out.textContent = '?';
    chip.appendChild(out);
    if (mark) {
        chip.appendChild(document.createTextNode(' '));
        chip.appendChild(mark);
    }
    line.appendChild(chip);
    return out;
}

/**
 * Renders one labelled chip line per fire-mode entry with the values of `stats`, a beam's damage
 * followed by its damage ranges, a projectile's base alpha, damage per second and flight distance,
 * and a tool beam's values; an entry that states none of them shows
 * that the catalogue names no value (REQ-INV-069). A mining laser's line follows the entries.
 *
 * @param {BpWeaponMode[]} modes the weapon's entries in list order
 * @param {ModeStat[]} stats the values the lines show, damage before fire rate
 * @param {KrtI18nDict} dict the recipe's translations
 * @param {string} lang a BCP 47 language tag such as `de` or `en`
 * @param {string} rateUnit the label of the fire rate's unit
 * @param {BpMiningLaser | null | undefined} laser the crafted mining laser's values, null for an
 *     item without them
 * @param {ApiDto<'PersonalBlueprintRecipeResponse'>['fireRateAssumptions']} [fireRateAssumptions]
 *     the assumptions the effect of quality on the fire rate rests on, empty or left out when it is
 *     evidenced
 * @returns {WeaponModeLines} the lines and the writer of their values
 */
export function renderWeaponModeLines(
    modes,
    stats,
    dict,
    lang,
    rateUnit,
    laser,
    fireRateAssumptions,
) {
    const element = document.createElement('div');
    element.className = 'krt-bp-mode-lines';
    element.setAttribute('role', 'group');
    element.setAttribute('aria-label', label(dict, 'modeLines'));
    const title = `${label(dict, 'statValueTitle')} · ${label(dict, 'statSourceP4K')}`;
    const withRole = namesSeveralAmmunitions(modes);
    /** @type {ModeCell[]} */
    const cells = [];
    modes.forEach((mode) => {
        const line = document.createElement('div');
        line.className = 'chip-line';
        const key = document.createElement('span');
        key.className = 'chip-line__key';
        key.textContent = modeLineKey(mode, withRole, dict);
        line.appendChild(key);
        let stated = false;
        stats.forEach((stat) => {
            const base = baseOf(mode, stat);
            if (base == null) {
                return;
            }
            stated = true;
            const pellets = stat === 'damage' ? (mode.pellets ?? 1) : 1;
            if (pellets > 1) {
                const out = appendChip(line, label(dict, 'modeDamagePerPellet'), title);
                const perShotOut = appendChip(line, label(dict, 'modeDamagePerShot'), title);
                cells.push({ stat, base, pellets, out, perShotOut, mark: null });
                return;
            }
            const name = label(dict, singleChipKey(mode, stat));
            const mark = stat === 'fireRate' ? estimatedMark(fireRateAssumptions, dict) : null;
            showMark(mark, null, false);
            cells.push({
                stat,
                base,
                pellets,
                out: appendChip(line, name, title, mark),
                perShotOut: null,
                mark,
            });
            if (stat === 'damage') {
                appendDamageRanges(line, mode, dict, lang);
            }
        });
        stated = appendProjectileValues(line, mode, dict, lang) || stated;
        stated = appendToolValues(line, mode, dict, lang) || stated;
        if (!stated) {
            const none = document.createElement('span');
            none.className = 'text-muted';
            none.textContent = label(dict, 'modeNoValue');
            line.appendChild(none);
        }
        element.appendChild(line);
    });
    const laserLine = laser ? renderMiningLaserLine(laser, dict, lang) : null;
    if (laserLine) {
        element.appendChild(laserLine);
    }
    return {
        element,
        show(stat, factor, additive) {
            cells.forEach((cell) => {
                if (cell.stat !== stat) {
                    return;
                }
                showMark(cell.mark, factor, additive);
                const value = formatModeRange(cell.base, factor, additive, 1, lang);
                cell.out.textContent = stat === 'fireRate' ? `${value} ${rateUnit}` : value;
                if (cell.perShotOut) {
                    cell.perShotOut.textContent = formatModeRange(
                        cell.base,
                        factor,
                        additive,
                        cell.pellets,
                        lang,
                    );
                }
            });
        },
    };
}
