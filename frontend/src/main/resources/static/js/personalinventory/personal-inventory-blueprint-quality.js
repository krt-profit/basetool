import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtI18nText } from '/js/kernel/krt-i18n.js';
import { estimatedMark } from '/js/personalinventory/personal-inventory-blueprint-evidence.js';
import {
    formatModifierChange,
    formatStatNumber,
    formatStatRange,
    indexBaseStats,
    isAdditive,
} from '/js/personalinventory/personal-inventory-blueprint-stats.js';
import {
    isActiveGroup,
    isOptional,
    keyOf,
    positionsOf,
    qualityRequest,
} from '/js/personalinventory/personal-inventory-blueprint-quality-request.js';
import {
    modeLineKey,
    namesSeveralAmmunitions,
    nominalDpsLabel,
} from '/js/personalinventory/personal-inventory-blueprint-weapon-modes.js';

/**
 * @typedef {ApiDto<'PersonalBlueprintRecipeResponse'>} QRecipe
 */

/**
 * @typedef {ApiDto<'BlueprintRequirementGroupDto'>} QGroup
 */

/**
 * @typedef {ApiDto<'BlueprintRequirementModifierDto'>} QModifier
 */

/**
 * @typedef {ApiDto<'RecipeQualityResponse'>} QResponse
 */

/**
 * @typedef {ApiDto<'RecipeQualityStat'>} QStat
 */

/**
 * @typedef {ApiDto<'RecipeQualityWeaponMode'>} QMode
 */

/**
 * @typedef {object} QualityView
 * @property {HTMLElement} element the block of combined values
 * @property {(mods: QModifier[], quality: number) => void} setQuality records a slider's quality
 *     for every recipe position of its modifiers and recomputes
 * @property {(group: QGroup) => HTMLElement | null} branchToggle the toggle that chooses an option
 *     group of a choose-n recipe or includes an optional group, null for a group a craft always
 *     fills
 * @property {() => void} refresh recomputes at the current branch and qualities
 */

/** The milliseconds a slider rests before its values are computed. */
const SETTLE_MS = 150;

/** The outcomes of a stat that come without a value. */
const STATES_WITHOUT_VALUE = new Set([
    'UNSUPPORTED_RANGE',
    'UNSUPPORTED_NUMERIC',
    'UNSUPPORTED_OVERLAP',
    'SELECTION_REQUIRED',
    'MISSING_INPUT',
    'INVALID_TARGET_VALUE',
]);

/**
 * Creates the recipe view's block of values combined over every recipe position at the chosen
 * branch and qualities, computed by the backend with the p4kx formula (REQ-INV-074).
 *
 * @param {QRecipe} recipe the recipe
 * @param {string} url the endpoint that computes the values
 * @param {KrtI18nDict} dict the recipe's translations
 * @param {string} lang a BCP 47 language tag such as `de` or `en`
 * @param {Record<string, string>} units the unit label per unit name
 * @returns {QualityView | null} the view, null for a recipe without a P4K recipe position
 */
export function createQualityView(recipe, url, dict, lang, units) {
    const groups = recipe.requirementGroups || [];
    const recipeWide = recipe.recipeModifiers || [];
    const allMods = recipeWide.concat(...groups.map((g) => g.modifiers || []));
    if (positionsOf(allMods).length === 0) {
        return null;
    }
    const options = groups.filter((g) => g.recipePosition && !isOptional(g));
    const required = recipe.requiredGroupCount;
    const choosing = required != null && required < options.length;

    /** @type {Set<string>} */
    const chosen = new Set();
    /** @type {Map<string, number>} */
    const qualities = new Map();
    /** @type {Map<string, HTMLInputElement>} */
    const toggles = new Map();
    /** @type {Map<string, QModifier>} */
    const labelOf = new Map();
    allMods.forEach((m) => {
        if (m.propertyKey && !labelOf.has(m.propertyKey)) {
            labelOf.set(m.propertyKey, m);
        }
    });
    const bases = indexBaseStats(recipe.baseStats);
    const modes = recipe.weaponModes || [];

    const element = document.createElement('section');
    element.className = 'krt-bp-quality-combined';
    element.setAttribute('data-testid', 'bp-quality-combined');
    const head = document.createElement('h4');
    head.textContent = krtI18nText(dict.qualityCombined, 'krtBlueprintsRecipeI18n.qualityCombined');
    element.appendChild(head);
    const hint = document.createElement('small');
    hint.textContent = krtI18nText(
        dict.qualityCombinedHint,
        'krtBlueprintsRecipeI18n.qualityCombinedHint',
    );
    element.appendChild(hint);
    if (choosing) {
        const choose = document.createElement('p');
        choose.className = 'krt-bp-quality-choose';
        choose.textContent = krtI18nText(
            dict.qualityChooseOptions,
            'krtBlueprintsRecipeI18n.qualityChooseOptions',
        )
            .replace('{0}', String(required))
            .replace('{1}', String(options.length));
        element.appendChild(choose);
    }
    const list = document.createElement('ul');
    list.className = 'krt-bp-quality-list';
    list.setAttribute('aria-live', 'polite');
    element.appendChild(list);

    /**
     * Appends the mark of an estimated value to it.
     *
     * @param {HTMLElement} out the value
     * @param {QStat['assumptions']} assumptions the assumptions the value rests on
     * @returns {void}
     */
    function appendEstimatedMark(out, assumptions) {
        const mark = estimatedMark(assumptions, dict);
        if (mark) {
            out.appendChild(document.createTextNode(' '));
            out.appendChild(mark);
        }
    }

    let sequence = 0;
    /** @type {number | undefined} */
    let timer;

    /**
     * Writes one stat's line.
     *
     * @param {QStat} stat the stat's values
     * @returns {HTMLElement} the line
     */
    function statLine(stat) {
        const line = document.createElement('li');
        const key = stat.propertyKey || '';
        const state = stat.state || '';
        const modifier = labelOf.get(key) || null;
        const name = document.createElement('span');
        name.className = 'krt-bp-quality-name';
        name.textContent = `${modifier?.label || key} `;
        line.appendChild(name);
        const out = document.createElement('output');
        const additive = isAdditive(modifier);
        const base = bases.get(key) || null;
        if (STATES_WITHOUT_VALUE.has(state)) {
            out.textContent = krtI18nText(
                dict[`qualityState${stat.state}`],
                `krtBlueprintsRecipeI18n.qualityState${stat.state}`,
            );
            line.classList.add('is-unavailable');
        } else if (base) {
            const change = stat.state === 'UNCHANGED' ? (additive ? 0 : 1) : stat.change;
            out.textContent = formatStatRange(base, change, lang, units, additive);
        } else if (stat.change != null) {
            out.textContent = formatModifierChange(stat.change, additive, null, lang, units);
        }
        appendEstimatedMark(out, stat.assumptions);
        line.appendChild(out);
        return line;
    }

    /**
     * Writes one fire-mode entry's line with its alpha and nominal damage per second.
     *
     * @param {QMode} values the entry's values at the qualities
     * @param {number} position the entry's position in the recipe's list
     * @param {boolean} withRole whether the line names the ammunition
     * @returns {HTMLElement | null} the line, null for an entry without those values or of another
     *     fire mode than the recipe's entry
     */
    function modeLine(values, position, withRole) {
        const mode = modes[position];
        if (
            mode?.modeIndex !== values.modeIndex ||
            (values.alpha == null && values.nominalDps == null)
        ) {
            return null;
        }
        const line = document.createElement('li');
        const name = document.createElement('span');
        name.className = 'krt-bp-quality-name';
        name.textContent = `${modeLineKey(mode, withRole, dict)} `;
        line.appendChild(name);
        const parts = [];
        if (values.alpha != null) {
            parts.push(
                `${krtI18nText(dict.modeAlpha, 'krtBlueprintsRecipeI18n.modeAlpha')} ${formatStatNumber(values.alpha, lang)}`,
            );
        }
        if (values.nominalDps != null) {
            parts.push(
                `${nominalDpsLabel(mode, dict)} ${formatStatNumber(values.nominalDps, lang)}`,
            );
        }
        const out = document.createElement('output');
        out.textContent = parts.join(' · ');
        if (values.nominalDps != null) {
            appendEstimatedMark(out, values.nominalDpsAssumptions);
        }
        line.appendChild(out);
        return line;
    }

    /**
     * Writes the computed values into the block.
     *
     * @param {QResponse | null} response the values, null when they could not be computed
     * @returns {void}
     */
    function render(response) {
        list.replaceChildren();
        if (!response || response.rejection) {
            const note = document.createElement('li');
            note.className = 'is-unavailable';
            note.textContent = response
                ? krtI18nText(dict.qualityRejected, 'krtBlueprintsRecipeI18n.qualityRejected')
                : krtI18nText(
                      dict.qualityUnavailable,
                      'krtBlueprintsRecipeI18n.qualityUnavailable',
                  );
            list.appendChild(note);
            return;
        }
        (response.stats || []).forEach((stat) => list.appendChild(statLine(stat)));
        const withRole = namesSeveralAmmunitions(modes);
        (response.weaponModes || []).forEach((values, position) => {
            const line = modeLine(values, position, withRole);
            if (line) {
                list.appendChild(line);
            }
        });
    }

    /**
     * Computes the values now; a response that a later request overtook is dropped.
     *
     * @returns {Promise<void>} settles when the block shows the values
     */
    async function compute() {
        sequence += 1;
        const mine = sequence;
        element.setAttribute('aria-busy', 'true');
        const result = await krtFetch.write({
            method: 'POST',
            url,
            payload: qualityRequest({ groups, recipeWide, choosing, chosen, qualities }),
            toast: false,
            submitter: false,
            errorMessage: krtI18nText(
                dict.qualityUnavailable,
                'krtBlueprintsRecipeI18n.qualityUnavailable',
            ),
        });
        if (mine !== sequence) {
            return;
        }
        element.removeAttribute('aria-busy');
        render(result.ok ? /** @type {QResponse} */ (result.body) : null);
    }

    /**
     * Computes the values once the sliders rest.
     *
     * @returns {void}
     */
    function schedule() {
        window.clearTimeout(timer);
        timer = window.setTimeout(() => {
            void compute();
        }, SETTLE_MS);
    }

    /**
     * Enables only as many option toggles as a craft fills, keeping the checked ones changeable.
     *
     * @returns {void}
     */
    function limitToggles() {
        if (!choosing || required == null) {
            return;
        }
        const full = options.filter((g) => isActiveGroup(g, choosing, chosen)).length >= required;
        options.forEach((g) => {
            const toggle = g.recipePosition && toggles.get(keyOf(g.recipePosition));
            if (toggle) {
                toggle.disabled = full && !toggle.checked;
            }
        });
    }

    return {
        element,
        setQuality(mods, quality) {
            positionsOf(mods).forEach((p) => qualities.set(keyOf(p), Math.round(quality)));
            schedule();
        },
        branchToggle(group) {
            if (!group.recipePosition || (!isOptional(group) && !choosing)) {
                return null;
            }
            const key = keyOf(group.recipePosition);
            const label = document.createElement('label');
            label.className = 'krt-bp-quality-branch';
            const toggle = document.createElement('input');
            toggle.type = 'checkbox';
            toggle.addEventListener('change', () => {
                if (toggle.checked) {
                    chosen.add(key);
                } else {
                    chosen.delete(key);
                }
                limitToggles();
                schedule();
            });
            toggles.set(key, toggle);
            label.appendChild(toggle);
            const text = document.createElement('span');
            text.textContent = isOptional(group)
                ? krtI18nText(dict.qualityUseOptional, 'krtBlueprintsRecipeI18n.qualityUseOptional')
                : krtI18nText(dict.qualityUseOption, 'krtBlueprintsRecipeI18n.qualityUseOption');
            label.appendChild(text);
            return label;
        },
        refresh: schedule,
    };
}
