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
