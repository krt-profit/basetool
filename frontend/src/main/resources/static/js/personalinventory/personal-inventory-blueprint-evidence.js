import { krtI18nText } from '/js/kernel/krt-i18n.js';

/** @typedef {NonNullable<ApiDto<'RecipeQualityStat'>['assumptions']>[number]} BpValueAssumption */

/**
 * Names the assumptions of an estimated value (REQ-LCALC-001).
 *
 * @param {BpValueAssumption[]} assumptions the assumptions
 * @param {KrtI18nDict} dict the recipe's translations
 * @returns {string} one sentence per assumption
 */
function assumptionText(assumptions, dict) {
    return assumptions
        .map((name) =>
            krtI18nText(dict[`assumption${name}`], `krtBlueprintsRecipeI18n.assumption${name}`),
        )
        .join(' ');
}

/**
 * Reads the word that marks an estimated value.
 *
 * @param {KrtI18nDict} dict the recipe's translations
 * @returns {string} the word
 */
function estimatedText(dict) {
    return krtI18nText(dict.estimated, 'krtBlueprintsRecipeI18n.estimated');
}

/**
 * Renders the mark of an estimated value, „geschätzt", with its assumptions as the tooltip.
 *
 * @param {BpValueAssumption[] | null | undefined} assumptions the assumptions the value rests on
 * @param {KrtI18nDict} dict the recipe's translations
 * @returns {HTMLElement | null} the mark, null for an evidenced value
 */
export function estimatedMark(assumptions, dict) {
    if (!assumptions || assumptions.length === 0) {
        return null;
    }
    const mark = document.createElement('small');
    mark.className = 'krt-bp-estimated';
    mark.title = assumptionText(assumptions, dict);
    mark.textContent = estimatedText(dict);
    return mark;
}

/** How far a factor may lie from 1, or a summand from 0, and still change nothing. */
const CHANGE_TOLERANCE = 1e-9;

/**
 * Shows the mark of an estimated change only while there is a change.
 *
 * @param {HTMLElement | null} mark the mark, null for an evidenced value
 * @param {number | null | undefined} factor the modifier value, null when unknown
 * @param {boolean} additive whether the modifier value is a summand
 * @returns {void}
 */
export function showMark(mark, factor, additive) {
    if (mark) {
        const neutral = additive ? 0 : 1;
        mark.hidden = factor == null || Math.abs(factor - neutral) <= CHANGE_TOLERANCE;
    }
}

/**
 * Lists the assumptions behind the values a recipe view marks.
 *
 * @param {BpValueAssumption[] | null | undefined} fireRate the assumptions of a changed fire rate
 * @param {ApiDto<'BlueprintWeaponModeDto'>[]} modes the crafted weapon's fire-mode entries
 * @returns {BpValueAssumption[]} each assumption once
 */
export function markedAssumptions(fireRate, modes) {
    const ofModes = modes.flatMap((mode) => mode.nominalDpsAssumptions || []);
    return [...new Set([...(fireRate || []), ...ofModes])];
}

/**
 * Renders the note that explains the mark without a tooltip.
 *
 * @param {BpValueAssumption[] | null | undefined} assumptions the assumptions of the marked values
 * @param {KrtI18nDict} dict the recipe's translations
 * @returns {HTMLElement | null} the note, null when no value is marked
 */
export function assumptionNote(assumptions, dict) {
    const mark = estimatedMark(assumptions, dict);
    if (!mark || !assumptions) {
        return null;
    }
    const note = document.createElement('p');
    note.className = 'krt-bp-estimated-note';
    note.appendChild(mark);
    note.appendChild(document.createTextNode(` ${assumptionText(assumptions, dict)}`));
    return note;
}
