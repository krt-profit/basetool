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

/**
 * Regression tests for the undo answers that leave open whether the undo happened (REQ-XCH-022):
 * the page then offers to reload instead of reporting a failure.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const context = vm.createContext({});
vm.runInContext(flattenModule('exchange/connected-apps-undo-outcome.js'), context);
const undoOutcomeUnknown = vm.runInContext('undoOutcomeUnknown', context);

for (const status of [0, 502, 504]) {
    assert.equal(undoOutcomeUnknown(status), true, `${status} leaves the outcome open`);
}
for (const status of [400, 403, 409, 500, 503]) {
    assert.equal(undoOutcomeUnknown(status), false, `${status} is an answer about the undo`);
}
