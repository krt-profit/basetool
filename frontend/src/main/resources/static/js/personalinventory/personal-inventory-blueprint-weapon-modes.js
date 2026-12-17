import { krtI18nText } from '/js/kernel/krt-i18n.js';
import {
    formatStatNumber,
    statValueAt,
} from '/js/personalinventory/personal-inventory-blueprint-stats.js';

/** @typedef {ApiDto<'BlueprintWeaponModeDto'>} BpWeaponMode */

/** @typedef {'damage' | 'fireRate'} ModeStat */

/**
 * @typedef {object} ModeCell
 * @property {ModeStat} stat the value the cell shows
 * @property {number} base the entry's base value: the damage of one projectile, a beam's damage per
 *     second or the fire rate
 * @property {number} pellets the projectiles per discharge, 1 for a fire rate
 * @property {HTMLElement} out the value output, per projectile for a damage
 * @property {HTMLElement | null} perShotOut the damage per discharge, null for one projectile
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
 * Appends a data chip „label value" to a line.
 *
 * @param {HTMLElement} line the line
 * @param {string} name the chip's label
 * @param {string} title the chip's tooltip
 * @returns {HTMLElement} the chip's value output
 */
function appendChip(line, name, title) {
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
    line.appendChild(chip);
    return out;
}

/**
 * Renders one labelled chip line per fire-mode entry with the values of `stats`, a beam's damage
 * followed by its damage ranges, and a tool beam's values; an entry that states none of them shows
 * that the catalogue names no value (REQ-INV-069).
 *
 * @param {BpWeaponMode[]} modes the weapon's entries in list order
 * @param {ModeStat[]} stats the values the lines show, damage before fire rate
 * @param {KrtI18nDict} dict the recipe's translations
 * @param {string} lang a BCP 47 language tag such as `de` or `en`
 * @param {string} rateUnit the label of the fire rate's unit
 * @returns {WeaponModeLines} the lines and the writer of their values
 */
export function renderWeaponModeLines(modes, stats, dict, lang, rateUnit) {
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
                cells.push({ stat, base, pellets, out, perShotOut });
                return;
            }
            const name = label(dict, singleChipKey(mode, stat));
            cells.push({
                stat,
                base,
                pellets,
                out: appendChip(line, name, title),
                perShotOut: null,
            });
            if (stat === 'damage') {
                appendDamageRanges(line, mode, dict, lang);
            }
        });
        stated = appendToolValues(line, mode, dict, lang) || stated;
        if (!stated) {
            const none = document.createElement('span');
            none.className = 'text-muted';
            none.textContent = label(dict, 'modeNoValue');
            line.appendChild(none);
        }
        element.appendChild(line);
    });
    return {
        element,
        show(stat, factor, additive) {
            cells.forEach((cell) => {
                if (cell.stat !== stat) {
                    return;
                }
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
