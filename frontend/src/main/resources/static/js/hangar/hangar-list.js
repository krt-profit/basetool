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

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { bindListFilter } from '/js/kernel/krt-list-filter.js';
import { krtPageSections } from '/js/kernel/krt-page-sections.js';

/**
 * Coordinates hangar filters and paging with live changes to the same rows.
 *
 * @param {KrtPageSections} sections the hangar rooms and sections
 * @param {Omit<Parameters<typeof bindListFilter>[0], 'navigate'>} options the list and its filters
 */
export function bindHangarList(sections, options) {
    if (!options.results) return;
    const container = `#${options.results.id}`;
    const catalogue = krtPageSections.create({
        topicClass: 'CATALOGUE',
        topic: 'catalogue',
        sections: { catalogue: { container } },
        pageUrl: () => window.location.pathname + window.location.search,
        receiver: { coalesceMs: 1500 },
    });
    const list = sections.receiver ? sections : catalogue;
    const keys = Object.keys(list.sections).filter((key) => !list.sections[key].signal);

    /**
     * Rechecks changes held by focus on a filter or link the swap removed.
     *
     * @param {string} url the requested list address
     */
    async function navigate(url) {
        const coverCatalogue = list === catalogue ? null : catalogue.receiver?.beginRefresh();
        const [shown] = await list.refresh(keys, { navigateTo: url });
        coverCatalogue?.(shown ? ['catalogue'] : []);
        if (shown) {
            sections.receiver?.flushReadyDeferred();
            catalogue.receiver?.flushReadyDeferred();
        }
    }

    bindListFilter({ ...options, navigate });
    krtFetch.bindSwap({ container, history: true }, navigate);
}
