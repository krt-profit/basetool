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

/* global MSG_UNIT_PIECE, MSG_UNIT_SCU, INV_ADD_MSG, INV_ORDER_NEED_MSG */

import { formatNumber } from '/js/kernel/krt-number-format.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { krtScuInput } from '/js/kernel/scu-decimal-input.js';
import { krtNumberInput } from '/js/kernel/krt-number-input.js';
import { isConflict } from '/js/kernel/krt-conflict.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { renderOwnerPicker } from '/js/kernel/krt-owner-picker.js';
import { krtPageSections } from '/js/kernel/krt-page-sections.js';
import { refreshProvisionPicker, provisionReady } from '/js/inventory/inventory-provision.js';
import {
    addEntryRow,
    applyEntryMode,
    currentCatalogMode,
    entryField,
    entryQuantityType,
    entryRows,
    markRefusedEntry,
    onEntriesChanged,
    removeEntryRow,
    syncGameItemNameEcho,
    updateEntryUnit,
} from '/js/inventory/inventory-input-entries.js';
import { registerDraftAdapter } from '/js/kernel/krt-drafts.js';
import { rowCountAdapter } from '/js/kernel/krt-draft-rows.js';

document.addEventListener('DOMContentLoaded', () => {
    const entries = document.getElementById('inventory-entries');
    if (entries) {
        entries.addEventListener('change', onEntryChange);
        entries.addEventListener('input', onEntryInput);
    }
    onEntriesChanged(() => {
        syncPersonalAllocations();
        scheduleMergeProbe();
    });

    ['owningOrgUnitId', 'personal', 'stolen'].forEach((id) => {
        const field = document.getElementById(id);
        if (field) field.addEventListener('change', scheduleMergeProbe);
    });

    captureOwnOwnerOptions();
    const userSelect = document.getElementById('userId');
    if (userSelect) {
        userSelect.addEventListener('change', reloadOwnerPickerForUser);
    }

    const personalToggle = document.getElementById('personal');
    if (personalToggle) {
        personalToggle.addEventListener('change', syncPersonalAllocations);
    }

    document.addEventListener('click', (event) => {
        const target = /** @type {Element} */ (event.target);
        if (target.closest('[data-trigger="inv-input-add-order"]')) {
            addAllocRow('jobOrder');
        } else if (target.closest('[data-trigger="inv-input-add-mission"]')) {
            addAllocRow('mission');
        } else if (target.closest('[data-trigger="inv-input-remove-alloc"]')) {
            removeAllocRow(
                /** @type {Element} */ (target.closest('[data-trigger="inv-input-remove-alloc"]')),
            );
        }
    });
    document.addEventListener('input', (event) => {
        const target = /** @type {Element} */ (event.target);
        if (target.matches('[data-alloc-amount]') || target.id === 'amount') {
            updateAllocOver();
        }
    });
    document.addEventListener('change', (event) => {
        const target = /** @type {Element} */ (event.target);
        if (target.matches('[data-alloc-target]')) {
            updateAllocOver();
            refreshInputProvisions();
        } else if (target.matches('input[name="inventoryCatalogMode"]')) {
            applyCatalogMode();
        }
    });

    applyCatalogMode();

    startOrderNeedsLiveSync();
});

function startOrderNeedsLiveSync() {
    if (!document.getElementById('jobOrderAllocGroup')) {
        return;
    }
    krtPageSections.create({
        topicClass: 'ORDERS_QUEUE',
        sections: {
            demand: { container: '#jobOrderAllocGroup', fragmentValue: 'demand' },
        },
        topic: 'orders',
        receiver: {
            coalesceMs: 1500,
            refresh: refreshOrderNeeds,
        },
    });
}
function refreshOrderNeeds() {
    krtFetch
        .getJson('/inventory/order-needs')
        .then((needs) => {
            if (!needs) return;
            orderNeeds = needs;
            refreshInputProvisions();
            relabelOrderOptions();
        })
        .catch(() => {});
}

/**
 * Whether a control belongs to the first entry row, the only one the allocations follow.
 *
 * @param {Element} control the control
 * @returns {boolean} true for a control of the first row
 */
function inFirstEntry(control) {
    const first = entryRows()[0];
    return !!first && first.contains(control);
}

/**
 * Reacts to a changed entry field: a catalog pick adapts its row and, in the first row, the order
 * options; a location or catalog pick re-probes for mergeable stock.
 *
 * @param {Event} event the change event
 */
function onEntryChange(event) {
    const target = event.target;
    if (!(target instanceof HTMLInputElement || target instanceof HTMLSelectElement)) return;
    const row = target.closest('[data-entry-row]');
    if (!row) return;
    const field = target.getAttribute('data-entry-field');
    if (field === 'materialId' || field === 'gameItemId') {
        if (field === 'gameItemId') syncGameItemNameEcho(target);
        updateEntryUnit(row);
        if (inFirstEntry(target)) filterOrderSelects(target.value);
        scheduleMergeProbe();
    } else if (field === 'locationId') {
        scheduleMergeProbe();
    }
}

/**
 * Reacts to typing in an entry field: the first row's quality relabels the order options and
 * refreshes the provisions; any quality re-probes for mergeable stock.
 *
 * @param {Event} event the input event
 */
function onEntryInput(event) {
    const target = event.target;
    if (!(target instanceof HTMLInputElement)) return;
    if (target.getAttribute('data-entry-field') !== 'quality') return;
    if (inFirstEntry(target)) {
        relabelOrderOptions();
        refreshInputProvisions();
    }
    scheduleMergeProbe();
}

function activeCatalogId() {
    const first = entryRows()[0];
    const control = first
        ? entryField(first, currentCatalogMode() === 'item' ? 'gameItemId' : 'materialId')
        : null;
    return control ? control.value : '';
}

function applyCatalogMode() {
    applyEntryMode();
    syncPersonalAllocations();
    filterOrderSelects(activeCatalogId());
    scheduleMergeProbe();
}

let mergeProbeTimer = 0;
let mergeProbeSequence = 0;

/**
 * Shows or hides the merge opt-in row; hiding it clears the checkbox.
 *
 * @param {boolean} visible whether the row is shown
 */
function setMergeOptInVisible(visible) {
    const mergeRow = document.getElementById('merge-stock-row');
    const mergeCheckbox = /** @type {HTMLInputElement | null} */ (
        document.getElementById('mergeStock')
    );
    if (!mergeRow) return;
    mergeRow.hidden = !visible;
    if (!visible && mergeCheckbox) mergeCheckbox.checked = false;
}

/**
 * The trimmed value of an enabled form field, or an empty string.
 *
 * @param {string} id the field's element id
 * @returns {string} the value
 */
function fieldValue(id) {
    const el = /** @type {HTMLInputElement | HTMLSelectElement | null} */ (
        document.getElementById(id)
    );
    return el && !el.disabled ? String(el.value || '').trim() : '';
}

/**
 * Whether a checkbox is ticked.
 *
 * @param {string} id the checkbox's element id
 * @returns {boolean} true when it exists and is ticked
 */
function fieldChecked(id) {
    const el = /** @type {HTMLInputElement | null} */ (document.getElementById(id));
    return !!(el && el.checked);
}

/**
 * The trimmed value of an enabled field of an entry row, or an empty string.
 *
 * @param {Element} row the entry row
 * @param {string} field the field name
 * @returns {string} the value
 */
function entryValue(row, field) {
    const control = entryField(row, field);
    return control && !control.disabled ? String(control.value || '').trim() : '';
}

/**
 * The merge-candidate queries of the entries that could join held stock: complete SCU material
 * entries, each with the holder, pool and markers the booking shares (REQ-INV-026).
 *
 * @returns {string[]} the distinct query strings; empty in item mode or without such an entry
 */
function mergeProbeQueries() {
    if (currentCatalogMode() !== 'material') return [];
    /** @type {Set<string>} */
    const queries = new Set();
    entryRows().forEach((row) => {
        if (entryQuantityType(row) !== 'SCU') return;
        const materialId = entryValue(row, 'materialId');
        const locationId = entryValue(row, 'locationId');
        const quality = entryValue(row, 'quality');
        if (!materialId || !locationId || !/^\d+$/.test(quality)) return;
        const params = new URLSearchParams({
            materialId,
            locationId,
            quality,
            personal: String(fieldChecked('personal')),
            stolen: String(fieldChecked('stolen')),
        });
        const userId = fieldValue('userId');
        if (userId) params.set('userId', userId);
        const owningOrgUnitId = fieldValue('owningOrgUnitId');
        if (owningOrgUnitId) params.set('owningOrgUnitId', owningOrgUnitId);
        queries.add(params.toString());
    });
    return Array.from(queries);
}

/**
 * Re-probes every mergeable entry after a short pause and offers the shared merge opt-in when
 * any of them matches held stock; a failed probe offers it as well.
 */
function scheduleMergeProbe() {
    window.clearTimeout(mergeProbeTimer);
    const queries = mergeProbeQueries();
    const sequence = ++mergeProbeSequence;
    if (queries.length === 0) {
        setMergeOptInVisible(false);
        return;
    }
    mergeProbeTimer = window.setTimeout(() => {
        Promise.all(
            queries.map((query) =>
                krtFetch
                    .getJson(`/inventory/merge-candidates?${query}`)
                    .then((answer) => !!(answer && answer.exists))
                    .catch(() => true),
            ),
        ).then((matches) => {
            if (sequence !== mergeProbeSequence) return;
            setMergeOptInVisible(matches.some(Boolean));
        });
    }, 250);
}

/** @type {{nodes: Node[], value: string, visible: boolean, required: boolean} | null} */
let ownOwnerOptions = null;
let ownerReloadSequence = 0;

function ownerPickerParts() {
    const select = /** @type {HTMLSelectElement | null} */ (
        document.getElementById('owningOrgUnitId')
    );
    const wrapper = select ? select.closest('.owner-picker') : null;
    return select && wrapper ? { select, wrapper } : null;
}

function captureOwnOwnerOptions() {
    const parts = ownerPickerParts();
    if (!parts) return;
    ownOwnerOptions = {
        nodes: /** @type {Node[]} */ (
            Array.prototype.map.call(parts.select.childNodes, (/** @type {Node} */ node) => {
                return node.cloneNode(true);
            })
        ),
        value: parts.select.value,
        visible: !parts.wrapper.classList.contains('is-hidden'),
        required: parts.select.required,
    };
}

function restoreOwnOwnerOptions() {
    const parts = ownerPickerParts();
    if (!parts || !ownOwnerOptions) return;
    parts.select.replaceChildren.apply(
        parts.select,
        ownOwnerOptions.nodes.map((node) => {
            return node.cloneNode(true);
        }),
    );
    parts.select.value = ownOwnerOptions.value;
    parts.select.required = ownOwnerOptions.required;
    parts.wrapper.classList.toggle('is-hidden', !ownOwnerOptions.visible);
}

/**
 * Rebuilds the owner picker from a user's stampable memberships.
 *
 * @param {unknown} memberships the answer of the memberships endpoint
 */
function renderOwnerOptions(memberships) {
    const parts = ownerPickerParts();
    if (!parts) return;
    const count = renderOwnerPicker(
        parts.select,
        memberships,
        parts.wrapper.getAttribute('data-owner-picker-active'),
    );
    const visible = count > 1;
    parts.select.required = visible && !parts.select.value;
    parts.wrapper.classList.toggle('is-hidden', !visible);
}

function reloadOwnerPickerForUser() {
    const sequence = ++ownerReloadSequence;
    const userId = fieldValue('userId');
    if (!ownerPickerParts()) {
        scheduleMergeProbe();
        return;
    }
    if (!userId) {
        restoreOwnOwnerOptions();
        scheduleMergeProbe();
        return;
    }
    krtFetch
        .getJson(`/users/${encodeURIComponent(userId)}/memberships?allKinds=true&ownerPicker=true`)
        .catch(() => {
            return [];
        })
        .then((memberships) => {
            if (sequence !== ownerReloadSequence) return;
            renderOwnerOptions(memberships);
            scheduleMergeProbe();
        });
}

/**
 * The amount inputs left blank in a dimension that has two or more targets.
 *
 * @param {string} dimension `jobOrder` or `mission`
 * @returns {HTMLInputElement[]} the blank inputs
 */
function blankAmountRows(dimension) {
    const targeted = allocTargetedRows(dimension);
    if (targeted.length < 2) return [];
    return /** @type {HTMLInputElement[]} */ (
        targeted
            .map((select) => {
                const row = select.closest('[data-alloc-row]');
                return row ? row.querySelector('[data-alloc-amount]') : null;
            })
            .filter((input) => {
                return (
                    !!input &&
                    String(/** @type {HTMLInputElement} */ (input).value || '').trim() === ''
                );
            })
    );
}

function markBlankAllocationAmounts() {
    const blank = blankAmountRows('jobOrder').concat(blankAmountRows('mission'));
    /** @type {NodeListOf<HTMLInputElement>} */ (
        document.querySelectorAll('[data-alloc-amount]')
    ).forEach((input) => {
        if (blank.indexOf(input) >= 0) {
            input.setAttribute('aria-invalid', 'true');
        } else {
            input.removeAttribute('aria-invalid');
        }
    });
    const hint = document.getElementById('inputAllocAmountMissing');
    if (hint) hint.hidden = blank.length === 0;
    return blank;
}

/**
 * The element ids and name prefix of one allocation dimension.
 *
 * @param {string} dimension `jobOrder` or `mission`
 * @returns {{rows: string, template: string, prefix: string, group: string, singleHint: string}} the config
 */
function allocConfig(dimension) {
    return dimension === 'jobOrder'
        ? {
              rows: 'jobOrderAllocRows',
              template: 'jobOrderRowTemplate',
              prefix: 'jobOrderAllocations',
              group: 'jobOrderAllocGroup',
              singleHint: 'jobOrderAllocSingleHint',
          }
        : {
              rows: 'missionAllocRows',
              template: 'missionRowTemplate',
              prefix: 'missionAllocations',
              group: 'missionAllocGroup',
              singleHint: 'missionAllocSingleHint',
          };
}

/**
 * The target selects of a dimension that have a value.
 *
 * @param {string} dimension `jobOrder` or `mission`
 * @returns {HTMLSelectElement[]} the selects
 */
function allocTargetedRows(dimension) {
    return /** @type {HTMLSelectElement[]} */ (
        Array.prototype.filter.call(
            document.querySelectorAll(`#${allocConfig(dimension).rows} [data-alloc-target]`),
            (/** @type {HTMLSelectElement} */ select) => {
                return !!select.value;
            },
        )
    );
}

/**
 * Shows the single-target hint while a dimension has at most one target.
 *
 * @param {string} dimension `jobOrder` or `mission`
 */
function updateAllocSingleHint(dimension) {
    const hint = document.getElementById(allocConfig(dimension).singleHint);
    if (!hint) return;
    hint.hidden = allocTargetedRows(dimension).length > 1;
}

/**
 * Renumbers the form field names of a dimension's rows.
 *
 * @param {string} dimension `jobOrder` or `mission`
 */
function reindexAllocRows(dimension) {
    const cfg = allocConfig(dimension);
    const container = document.getElementById(cfg.rows);
    if (!container) return;
    container.querySelectorAll('[data-alloc-row]').forEach((row, index) => {
        const select = /** @type {HTMLSelectElement | null} */ (
            row.querySelector('[data-alloc-target]')
        );
        const amount = /** @type {HTMLInputElement | null} */ (
            row.querySelector('[data-alloc-amount]')
        );
        if (select) select.name = `${cfg.prefix}[${index}].targetId`;
        if (amount) amount.name = `${cfg.prefix}[${index}].amount`;
        const claimId = row.querySelector('[data-provision-claim-id]');
        const claimVersion = row.querySelector('[data-provision-claim-version]');
        if (claimId instanceof HTMLInputElement)
            claimId.name = `${cfg.prefix}[${index}].provisionClaimId`;
        if (claimVersion instanceof HTMLInputElement)
            claimVersion.name = `${cfg.prefix}[${index}].provisionClaimVersion`;
    });
}

/**
 * Appends an empty allocation row to a dimension; its amount is enhanced as a number field at once,
 * so a value written into it is read as canonical (REQ-UI-037).
 *
 * @param {string} dimension `jobOrder` or `mission`
 */
function addAllocRow(dimension) {
    const cfg = allocConfig(dimension);
    const container = document.getElementById(cfg.rows);
    const template = /** @type {HTMLTemplateElement | null} */ (
        document.getElementById(cfg.template)
    );
    if (!container || !template) return;
    const fragment = /** @type {DocumentFragment} */ (template.content.cloneNode(true));
    const row = fragment.querySelector('[data-alloc-row]');
    container.appendChild(fragment);
    if (row) krtNumberInput.enhanceWithin(row);
    reindexAllocRows(dimension);
    if (dimension === 'jobOrder') {
        filterOrderSelects(activeCatalogId());
    }
    updateAllocOver();
}

/**
 * Removes the allocation row of a remove button.
 *
 * @param {Element} button the remove button
 */
function removeAllocRow(button) {
    const row = button.closest('[data-alloc-row]');
    if (!row) return;
    const missionContainer = document.getElementById('missionAllocRows');
    const dimension = missionContainer && missionContainer.contains(row) ? 'mission' : 'jobOrder';
    row.remove();
    reindexAllocRows(dimension);
    updateAllocOver();
}

/**
 * Disables the job orders that do not need the picked catalog entry.
 *
 * @param {string} catalogId the picked material or game item id
 */
function filterOrderSelects(catalogId) {
    const attr = currentCatalogMode() === 'item' ? 'data-game-items' : 'data-materials';
    /** @type {NodeListOf<HTMLSelectElement>} */ (
        document.querySelectorAll('#jobOrderAllocRows [data-alloc-target]')
    ).forEach((select) => {
        let hasSelectedValid = false;
        for (let i = 1; i < select.options.length; i++) {
            const option = select.options[i];
            const idsStr = option.getAttribute(attr);
            const compatible = !catalogId || (idsStr && idsStr.split(',').includes(catalogId));
            option.style.display = compatible ? '' : 'none';
            option.disabled = !compatible;
            if (compatible && option.selected) hasSelectedValid = true;
        }
        if (select.selectedIndex > 0 && !hasSelectedValid) select.value = '';
    });
    relabelOrderOptions();
    refreshInputProvisions();
    updateAllocOver();
}

/**
 * One outstanding need of an order, as embedded in `data-order-needs`.
 *
 * @typedef {object} OrderNeedBucket
 * @property {string} [materialId] the material the need is for
 * @property {string} [gameItemId] the game item the need is for
 * @property {number} [outstandingAmount] the amount still missing
 * @property {number} [qualityFloor] the minimum quality required
 */

let orderNeeds = readEmbeddedOrderNeeds();

/**
 * Reads the order needs the page embedded.
 *
 * @returns {Record<string, any>} the needs by dimension, empty when missing or malformed
 */
function readEmbeddedOrderNeeds() {
    const group = document.getElementById('jobOrderAllocGroup');
    const raw = group ? group.getAttribute('data-order-needs') : '';
    if (!raw) return {};
    try {
        return JSON.parse(raw) || {};
    } catch (_malformed) {
        return {};
    }
}

/**
 * The order needs of one catalog mode, keyed by order id.
 *
 * @param {boolean} itemMode true for game items, false for materials
 * @returns {Record<string, any>} the needs
 */
function needsMapFor(itemMode) {
    const key = itemMode ? 'gameItems' : 'materials';
    return (orderNeeds && orderNeeds[key]) || {};
}

/**
 * The outstanding amount and quality floor an order still needs of a material.
 *
 * @param {string} orderId the order id
 * @param {string} materialId the material id
 * @returns {{outstanding: number, floor: number | null} | null} the need, null when the order has none
 */
function orderNeedFor(orderId, materialId) {
    const buckets = needsMapFor(false)[orderId];
    if (!buckets || !buckets.length || !materialId) return null;
    let outstanding = 0;
    /** @type {number | null} */
    let floor = null;
    let matched = false;
    buckets.forEach((/** @type {OrderNeedBucket} */ bucket) => {
        if (bucket.materialId !== materialId) return;
        matched = true;
        if (typeof bucket.outstandingAmount === 'number') outstanding += bucket.outstandingAmount;
        if (
            typeof bucket.qualityFloor === 'number' &&
            (floor === null || bucket.qualityFloor > floor)
        ) {
            floor = bucket.qualityFloor;
        }
    });
    return matched ? { outstanding, floor } : null;
}

/**
 * The outstanding amount an order still needs of a game item.
 *
 * @param {string} orderId the order id
 * @param {string} gameItemId the game item id
 * @returns {{outstanding: number, floor: null} | null} the need, null when the order has none
 */
function orderItemNeedFor(orderId, gameItemId) {
    const needs = needsMapFor(true)[orderId];
    if (!needs || !needs.length || !gameItemId) return null;
    const match = needs.find((/** @type {OrderNeedBucket} */ need) => {
        return need.gameItemId === gameItemId;
    });
    if (!match) return null;
    return {
        outstanding: typeof match.outstandingAmount === 'number' ? match.outstandingAmount : 0,
        floor: null,
    };
}

/**
 * The quantity type of the material the first entry names.
 *
 * @returns {string} `PIECE`, `SCU` or empty
 */
function pickedMaterialQuantityType() {
    const first = entryRows()[0];
    return first ? entryQuantityType(first) : '';
}

/**
 * Formats an order need: whole for pieces, three decimals for SCU.
 *
 * @param {number | string} amount the amount
 * @param {boolean} isPiece whether it is counted in whole pieces
 * @returns {string} the formatted amount
 */
function formatNeedAmount(amount, isPiece) {
    const n = typeof amount === 'number' ? amount : parseFloat(amount);
    if (isNaN(n)) return '0';
    return isPiece
        ? formatNumber(Math.round(n), 0, document.documentElement.lang)
        : formatNumber(n, 3, document.documentElement.lang);
}

function relabelOrderOptions() {
    const itemMode = currentCatalogMode() === 'item';
    const catalogId = activeCatalogId();
    const isPiece = itemMode || pickedMaterialQuantityType() === 'PIECE';
    const unit = isPiece ? MSG_UNIT_PIECE : MSG_UNIT_SCU;
    const qualityInput = /** @type {HTMLInputElement | null} */ (
        document.getElementById('quality')
    );
    const grade = itemMode ? NaN : parseInt(qualityInput ? qualityInput.value : '', 10);
    /** @type {NodeListOf<HTMLSelectElement>} */ (
        document.querySelectorAll('#jobOrderAllocRows [data-alloc-target]')
    ).forEach((select) => {
        for (let i = 1; i < select.options.length; i++) {
            applyOrderOptionLabel(select.options[i], catalogId, itemMode, isPiece, unit, grade);
        }
    });
    const template = /** @type {HTMLTemplateElement | null} */ (
        document.getElementById('jobOrderRowTemplate')
    );
    if (template && template.content) {
        /** @type {NodeListOf<HTMLOptionElement>} */ (
            template.content.querySelectorAll('[data-alloc-target] option')
        ).forEach((option) => {
            if (option.value) {
                applyOrderOptionLabel(option, catalogId, itemMode, isPiece, unit, grade);
            }
        });
    }
}

/**
 * Appends an order option's outstanding need and quality warning to its base label.
 *
 * @param {HTMLOptionElement} option the order option
 * @param {string} catalogId the picked material or game item id
 * @param {boolean} itemMode whether the catalog mode is game item
 * @param {boolean} isPiece whether the amounts are whole pieces
 * @param {string} unit the unit label
 * @param {number} grade the typed quality, NaN when none
 */
function applyOrderOptionLabel(option, catalogId, itemMode, isPiece, unit, grade) {
    if (!option.dataset.baseLabel) option.dataset.baseLabel = option.textContent;
    const base = option.dataset.baseLabel;
    const need = !catalogId
        ? null
        : itemMode
          ? orderItemNeedFor(option.value, catalogId)
          : orderNeedFor(option.value, catalogId);
    if (!need) {
        option.textContent = base;
        return;
    }
    /** @type {string[]} */
    const parts = [];
    parts.push(
        need.outstanding > 0
            ? INV_ORDER_NEED_MSG.outstanding.replace(
                  '{0}',
                  `${formatNeedAmount(need.outstanding, isPiece)} ${unit}`,
              )
            : INV_ORDER_NEED_MSG.covered,
    );
    if (need.floor !== null && !isNaN(grade) && grade < need.floor) {
        parts.push(INV_ORDER_NEED_MSG.qualityFloor.replace('{0}', String(need.floor)));
    }
    option.textContent = `${base} · ${parts.join(' · ')}`;
}

/**
 * The sum of a dimension's allocation amounts.
 *
 * @param {string} dimension `jobOrder` or `mission`
 * @returns {number} the sum
 */
function allocDimensionSum(dimension) {
    let sum = 0;
    /** @type {NodeListOf<HTMLInputElement>} */ (
        document.querySelectorAll(`#${allocConfig(dimension).rows} [data-alloc-amount]`)
    ).forEach((input) => {
        const value = parseFloat(input.value);
        if (!isNaN(value)) sum += value;
    });
    return sum;
}

function updateAllocOver() {
    updateAllocSingleHint('jobOrder');
    updateAllocSingleHint('mission');
    markBlankAllocationAmounts();
    const overEl = document.getElementById('inputAllocOver');
    if (!overEl) return;
    const amountEl = /** @type {HTMLInputElement | null} */ (document.getElementById('amount'));
    const raw = amountEl ? amountEl.value : '';
    const amount = amountEl ? krtScuInput.parse(raw) : parseFloat(raw);
    const total = isNaN(amount) ? 0 : amount;
    const over =
        allocDimensionSum('jobOrder') > total + 1e-6 || allocDimensionSum('mission') > total + 1e-6;
    overEl.hidden = !over;
}

/**
 * Shows the allocation groups only where they apply: not for a personal entry, the missions not
 * in item mode, and neither for a booking of several entries (REQ-INV-073), whose hint takes
 * their place; a hidden group loses its rows.
 */
function syncPersonalAllocations() {
    const personal = /** @type {HTMLInputElement | null} */ (document.getElementById('personal'));
    const on = !!(personal && personal.checked);
    const itemMode = currentCatalogMode() === 'item';
    const several = entryRows().length > 1;
    const singleEntryHint = document.getElementById('inputAllocSingleEntryHint');
    if (singleEntryHint) singleEntryHint.hidden = !several;
    ['jobOrder', 'mission'].forEach((dimension) => {
        const cfg = allocConfig(dimension);
        const hide = on || several || (dimension === 'mission' && itemMode);
        const group = document.getElementById(cfg.group);
        if (group) group.hidden = hide;
        if (hide) {
            const container = document.getElementById(cfg.rows);
            if (container) container.replaceChildren();
        }
    });
    updateAllocOver();
}

function initInventoryInput() {
    const form = /** @type {HTMLFormElement | null} */ (
        document.getElementById('inventory-input-form')
    );
    if (!form) return;
    form.addEventListener('submit', (event) => {
        event.preventDefault();
        if (
            !Array.from(form.querySelectorAll('#jobOrderAllocRows [data-alloc-row]')).every(
                provisionReady,
            )
        )
            return;
        const blank = markBlankAllocationAmounts();
        if (blank.length) {
            showFrontendErrorToast(INV_ADD_MSG.allocAmountMissing);
            blank[0].focus();
            return;
        }
        krtFetch.submitForm({
            form,
            submitter: form.querySelector('button[type="submit"]'),
            toast: false,
            errorMessage: INV_ADD_MSG.failed,
            onError(status, problem) {
                if (isConflict(status, problem)) refreshInputProvisions(true);
                let msg = INV_ADD_MSG.failed;
                const ownerRequired = krtFetch.ownerOrgUnitRequiredMessage(problem);
                const retired = krtFetch.catalogueRetiredMessage(problem);
                if (ownerRequired) msg = ownerRequired;
                else if (retired) msg = retired;
                else if (problem && problem.code === 'INVENTORY_PERSONAL_ASSIGNMENT')
                    msg = INV_ADD_MSG.personalAssignment;
                else if (problem && problem.code === 'INVENTORY_ALLOCATION_AMOUNT_MISSING')
                    msg = INV_ADD_MSG.allocAmountMissing;
                else if (problem && problem.code === 'INVENTORY_ALLOCATION_SINGLE_ENTRY')
                    msg = INV_ADD_MSG.allocSingleEntry;
                else if (problem && problem.code === 'VALIDATION') msg = INV_ADD_MSG.validation;
                else if (problem && problem.detail) msg = problem.detail;
                const entry = problem && typeof problem.entry === 'number' ? problem.entry : 0;
                if (entry > 0 && markRefusedEntry(entry)) {
                    msg = INV_ADD_MSG.entry.replace('{0}', String(entry)).replace('{1}', msg);
                }
                showFrontendErrorToast(msg);
                return true;
            },
            onSuccess(body) {
                const target = body && body.targetUrl ? body.targetUrl : '/inventory';
                window.location.assign(
                    `${
                        target + (target.indexOf('?') >= 0 ? '&' : '?')
                    }success=success.inventory.add`,
                );
            },
        });
    });
}

initInventoryInput();

/**
 * Builds the row-count adapter of one allocation dimension, whose rows are optional.
 *
 * @param {string} dimension `jobOrder` or `mission`
 * @returns {KrtDraftAdapter} the dimension's adapter
 */
function allocDraftRows(dimension) {
    return rowCountAdapter({
        rows: () =>
            Array.from(
                document.querySelectorAll(`#${allocConfig(dimension).rows} [data-alloc-row]`),
            ),
        add: () => addAllocRow(dimension),
        remove(row) {
            const button = row.querySelector('[data-trigger="inv-input-remove-alloc"]');
            if (button) removeAllocRow(button);
        },
        minimum: 0,
    });
}

/**
 * Switches the booking form to a catalog mode, enabling that mode's fields.
 *
 * @param {string} mode `material` or `item`
 */
function selectCatalogMode(mode) {
    const radio = document.querySelector(`input[name="inventoryCatalogMode"][value="${mode}"]`);
    if (radio instanceof HTMLInputElement) {
        radio.checked = true;
        applyCatalogMode();
    }
}

/**
 * Registers the draft adapter of the booking form (REQ-FE-041): it keeps the catalog mode, which
 * enables the fields the values go into, the number of entry rows and the number of job-order and
 * mission allocation rows, whose values the generic draft keeps by their indexed names.
 */
function registerInventoryInputDraft() {
    const bookedEntries = rowCountAdapter({
        rows: entryRows,
        add: () => addEntryRow(),
        remove: (row) => removeEntryRow(row),
        minimum: 1,
    });
    const orderRows = allocDraftRows('jobOrder');
    const missionRows = allocDraftRows('mission');
    /** @type {KrtDraftAdapter} */
    const adapter = {
        serialize(form) {
            return {
                mode: currentCatalogMode(),
                entries: bookedEntries.serialize(form),
                jobOrder: orderRows.serialize(form),
                mission: missionRows.serialize(form),
            };
        },
        restore(form, extra) {
            const parts =
                /** @type {{mode?: unknown, entries?: unknown, jobOrder?: unknown, mission?: unknown}} */ (
                    extra && typeof extra === 'object' ? extra : {}
                );
            selectCatalogMode(parts.mode === 'item' ? 'item' : 'material');
            bookedEntries.restore(form, parts.entries);
            orderRows.restore(form, parts.jobOrder);
            missionRows.restore(form, parts.mission);
        },
    };
    registerDraftAdapter('inventory-input-own', adapter);
    registerDraftAdapter('inventory-input-global', adapter);
}

registerInventoryInputDraft();

/**
 * Refreshes optional provision choices without changing the entered allocation amounts.
 * @param {boolean} [refreshObserved] permits a deliberate post-conflict version refresh
 */
function refreshInputProvisions(refreshObserved = false) {
    const material = currentCatalogMode() === 'material' ? activeCatalogId() : '';
    const quality = /** @type {HTMLInputElement | null} */ (document.getElementById('quality'));
    document.querySelectorAll('#jobOrderAllocRows [data-alloc-row]').forEach((row) => {
        const order = row.querySelector('[data-alloc-target]');
        refreshProvisionPicker(
            row,
            order instanceof HTMLSelectElement ? order.value : '',
            material,
            quality?.value || '',
            refreshObserved,
        );
    });
}
