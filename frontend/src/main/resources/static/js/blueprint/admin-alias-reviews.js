/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */

import { isConflict } from '/js/kernel/krt-conflict.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { krtPageSections } from '/js/kernel/krt-page-sections.js';
import { krtSearchableSelect } from '/js/kernel/krt-searchable-select.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';

const results = document.getElementById('alias-results');
const sections = krtPageSections.create({
    topicClass: 'CATALOGUE_ADMIN',
    topic: 'catalogue-admin',
    sections: { 'blueprint-aliases': { container: '#alias-results' } },
    pageUrl: () => location.pathname + location.search,
    dict: () => ({ refreshError: results?.dataset.loadError || '' }),
    keys: { refreshErrorKey: 'refreshError' },
    receiver: { coalesceMs: 1500 },
});
krtFetch.bindSwap({
    container: '#alias-results',
    history: true,
    errorMessage: results?.dataset.loadError,
});

/** Binds the queue and the modal to the proposal version opened by the reviewer. */
function bindReview() {
    const form = document.getElementById('alias-decision-form');
    const decision = document.getElementById('alias-decision');
    const target = document.getElementById('alias-target');
    const targetGroup = document.getElementById('alias-target-group');
    const confirm = document.getElementById('alias-confirm');
    const name = document.getElementById('alias-name');
    const product = document.getElementById('alias-product');
    if (
        !(form instanceof HTMLFormElement) ||
        !(decision instanceof HTMLSelectElement) ||
        !(target instanceof HTMLSelectElement) ||
        !targetGroup ||
        !(confirm instanceof HTMLButtonElement) ||
        !name ||
        !product
    )
        return;
    const searchUrl = target.dataset.searchUrl;
    krtSearchableSelect(target, {
        explicitChoice: true,
        hintText: window.krtComboboxI18n?.hint,
        invalidText: window.krtComboboxI18n?.invalid,
        loadingText: window.krtComboboxI18n?.loading,
        remoteSource: async (query) => {
            /** @type {ApiDto<'BlueprintProductDto'>[]} */
            const hits = await krtFetch.getJson(`${searchUrl}?q=${encodeURIComponent(query)}`);
            return hits.map((hit) => ({
                value: hit.productKey || '',
                label: `${hit.name} · ${hit.productKey}`,
            }));
        },
    });
    const picker = document.getElementById('alias-target');
    if (!(picker instanceof HTMLInputElement)) return;

    /** Enables confirmation only when the selected decision has all of its inputs. */
    const syncDecision = () => {
        const retarget = decision.value === 'RETARGET';
        targetGroup.hidden = !retarget;
        confirm.disabled =
            !decision.value ||
            (retarget && (!picker.value || picker.value === form.dataset.productKey));
    };

    decision.addEventListener('change', () => {
        if (decision.value !== 'RETARGET') picker.krtCombobox?.setValue('');
        syncDecision();
    });
    picker.addEventListener('change', syncDecision);
    results?.addEventListener('click', (event) => {
        const button =
            event.target instanceof Element
                ? event.target.closest('button[data-decision-url]')
                : null;
        if (!(button instanceof HTMLButtonElement)) return;
        form.dataset.url = button.dataset.decisionUrl;
        form.dataset.version = button.dataset.version;
        form.dataset.productKey = button.dataset.productKey;
        name.textContent = button.dataset.name || '';
        product.textContent = `${button.dataset.product} · ${button.dataset.productKey}`;
        decision.value = '';
        picker.krtCombobox?.setValue('');
        syncDecision();
        krtModal.open('alias-dialog');
    });

    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        if (confirm.disabled || !form.dataset.url) return;
        const url = form.dataset.url;
        const result = await sections.write({
            method: 'POST',
            url,
            submitter: confirm,
            payload: {
                version: Number(form.dataset.version),
                decision: decision.value,
                productKey: decision.value === 'RETARGET' ? picker.value : null,
            },
            onConflict() {
                showFrontendErrorToast(form.dataset.conflict || '');
                return true;
            },
        });
        if (result.ok || isConflict(result.status, result.body)) {
            if (form.dataset.url === url) krtModal.close('alias-dialog');
            await sections.refresh('blueprint-aliases', { broadcast: false });
        }
        syncDecision();
    });
}

bindReview();
