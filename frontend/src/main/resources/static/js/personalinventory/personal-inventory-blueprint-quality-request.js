/**
 * @typedef {ApiDto<'BlueprintRequirementGroupDto'>} QrGroup
 */

/**
 * @typedef {ApiDto<'BlueprintRequirementModifierDto'>} QrModifier
 */

/**
 * @typedef {ApiDto<'BlueprintRecipePositionDto'>} QrPosition
 */

/**
 * @typedef {object} QrBranch
 * @property {QrGroup[]} groups the recipe's requirement groups
 * @property {QrModifier[]} recipeWide the modifiers that apply to the whole recipe
 * @property {boolean} choosing whether a craft fills only some of the mandatory option groups
 * @property {Set<string>} chosen the keys of the chosen option groups and included optional groups
 * @property {Map<string, number>} qualities the slider quality per position key
 */

/**
 * Keys a recipe position for the maps of the recipe view.
 *
 * @param {QrPosition} position the position
 * @returns {string} the key
 */
export function keyOf(position) {
    return JSON.stringify([
        position.tierIndex,
        (position.slotPath || []).map((step) => [step.type, step.index ?? null]),
    ]);
}

/**
 * Whether a group is an optional cost of the recipe.
 *
 * @param {QrGroup} group the group
 * @returns {boolean} true when its position starts with an optional step
 */
export function isOptional(group) {
    return group.recipePosition?.slotPath?.[0]?.type === 'optional';
}

/**
 * Lists the recipe positions whose modifiers the formula evaluates, each once.
 *
 * @param {QrModifier[]} mods the modifiers
 * @returns {QrPosition[]} the positions in modifier order
 */
export function positionsOf(mods) {
    /** @type {Map<string, QrPosition>} */
    const positions = new Map();
    mods.forEach((m) => {
        if (m.recipePosition && m.valueKind) {
            positions.set(keyOf(m.recipePosition), m.recipePosition);
        }
    });
    return [...positions.values()];
}

/**
 * Whether a group's modifiers count at a branch: an optional group or an option of a choose-n
 * recipe once chosen, every other group with a P4K position always.
 *
 * @param {QrGroup} group the group
 * @param {boolean} choosing whether the recipe is choose-n
 * @param {Set<string>} chosen the chosen group keys
 * @returns {boolean} true when the group is active
 */
export function isActiveGroup(group, choosing, chosen) {
    if (!group.recipePosition) {
        return false;
    }
    if (isOptional(group) || choosing) {
        return chosen.has(keyOf(group.recipePosition));
    }
    return true;
}

/**
 * Builds the backend request of a branch: the chosen groups, and a quality for every position of
 * an active group that has a slider value. A position outside the branch sends no quality, so the
 * backend never rejects it as an unknown slot (REQ-INV-074).
 *
 * @param {QrBranch} branch the branch and qualities
 * @returns {ApiDto<'RecipeQualityRequest'>} the request
 */
export function qualityRequest(branch) {
    const active = branch.recipeWide.concat(
        ...branch.groups
            .filter((g) => isActiveGroup(g, branch.choosing, branch.chosen))
            .map((g) => g.modifiers || []),
    );
    /** @type {QrPosition[]} */
    const chosenGroups = [];
    branch.groups.forEach((g) => {
        if (g.recipePosition && branch.chosen.has(keyOf(g.recipePosition))) {
            chosenGroups.push(g.recipePosition);
        }
    });
    return {
        chosenGroups,
        qualities: positionsOf(active).flatMap((position) => {
            const quality = branch.qualities.get(keyOf(position));
            return quality == null ? [] : [{ position, quality }];
        }),
    };
}
