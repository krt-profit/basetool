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
 * Knows what lies on the map while its names are placed, and tells where another name may stand
 * (REQ-MAP-012).
 */

import { isMarker } from '/js/starmap/starmap-crowding.js';
import { leadsHome, standsByAnother } from '/js/starmap/starmap-leaders.js';
import { runsThrough } from '/js/starmap/starmap-lines.js';
import { markerBoxes } from '/js/starmap/starmap-rings.js';
import {
    clearance,
    hiddenArea,
    hiddenParts,
    isCut,
    LINE_OVER,
    overlap,
    roomCost,
} from '/js/starmap/starmap-room.js';

/** @import { MapNode, MapSize, ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { LabelSpot } from '/js/starmap/starmap-labels.js' */
/** @import { MapLeader } from '/js/starmap/starmap-leaders.js' */
/** @import { ScreenBox } from '/js/starmap/starmap-room.js' */
/** @import { SceneState } from '/js/starmap/starmap-scene.js' */

/** From how much shared room on something is covered, in square pixels. */
const COVERED = 1;

/** What the names of a level find on the map, those that are placed included. */
export class NameRoom {
    /**
     * @param {MapNode[]} nodes the nodes on screen
     * @param {MapSize} size the map area
     * @param {Pick<SceneState, 'selected' | 'cursor'>} state the chosen object and the keyboard's node
     * @param {{ marks: ScreenBox[], ways: ScreenPoint[][] }} drawn the boxes of the badges and signs, and
     *     the lines of the ways
     */
    constructor(nodes, size, { selected, cursor }, { marks, ways }) {
        this.selected = selected;
        this.size = size;
        this.ways = ways;
        /** Markers, badges, signs and names. */
        this.taken = [...markerBoxes(nodes, { selected, cursor }).map(({ box }) => box), ...marks];
        /** @type {ScreenBox[]} */
        this.names = [];
        /** @type {MapLeader[]} */
        this.lines = [];
        this.costAmongAll = roomCost(size, this.taken);
        this.costAmongNames = roomCost(size, this.names);
        const covered = hiddenParts(size);
        this.around = {
            nodes,
            boxes: [...marks, ...covered],
            lines: this.lines,
            state: { selected, cursor },
            size,
        };
        /** What a line finds that may run over marks. */
        this.aboveMarks = {
            ...this.around,
            nodes: /** @type {MapNode[]} */ ([]),
            boxes: [...covered],
        };
    }

    /**
     * Whether the name of a node may stand apart, joined by a line.
     *
     * @param {MapNode} node the node
     * @returns {boolean} true for a body and for the chosen object
     */
    mayStandApart(node) {
        return !isMarker(node) || node.id === this.selected;
    }

    /**
     * Whether a spot keeps clear of the lines of other names.
     *
     * @param {LabelSpot} spot the spot
     * @returns {boolean} true when none runs through it
     */
    isOffLines({ box }) {
        return !this.lines.some((line) => runsThrough(line, box));
    }

    /**
     * Whether no way of a layer runs through a spot.
     *
     * @param {LabelSpot} spot the spot
     * @returns {boolean} true for an open one
     */
    isOpen({ box }) {
        return !this.ways.some((way) => runsThrough(way, box));
    }

    /**
     * Whether a spot has no line, or one that leads to its object clear of everything else.
     *
     * @param {MapNode} node the node of the name
     * @param {LabelSpot} spot the spot
     * @returns {boolean} true when the line is clear
     */
    isClear(node, { leader, letters }) {
        return (
            !leader || (this.mayStandApart(node) && leadsHome(leader, node, letters, this.around))
        );
    }

    /**
     * Whether a name keeps clear of everything on the map.
     *
     * @param {MapNode} node the node of the name
     * @param {LabelSpot} spot the spot
     * @returns {boolean} true for a free spot with a clear line
     */
    isGood(node, spot) {
        return (
            this.costAmongAll(spot.box) < COVERED &&
            this.isOffLines(spot) &&
            this.isClear(node, spot)
        );
    }

    /**
     * Whether a name keeps clear of the other names, their lines, the buttons and the edge.
     *
     * @param {MapNode} node the node of the name
     * @param {LabelSpot} spot the spot
     * @returns {boolean} true when only marks and signs are in its way
     */
    isGoodAboveMarks(node, spot) {
        const { box, leader, letters } = spot;
        return (
            this.costAmongNames(box) < COVERED &&
            this.isOffLines(spot) &&
            (!leader || leadsHome(leader, node, letters, this.aboveMarks))
        );
    }

    /**
     * Whether a name with a line stands where it reads as that of another body.
     *
     * @param {MapNode} node the node of the name
     * @param {LabelSpot} spot the spot
     * @returns {boolean} false for a name without a line
     */
    misleads(node, { leader, letters }) {
        return leader !== null && standsByAnother(node, letters, this.around.nodes);
    }

    /**
     * Whether a spot lies on the map and clear of the buttons.
     *
     * @param {LabelSpot} spot the spot
     * @returns {boolean} true when nothing hides a part of the name
     */
    isInSight({ box }) {
        return !isCut(this.size, box);
    }

    /**
     * Measures how far a spot is from the edge of the map and the buttons.
     *
     * @param {LabelSpot} spot the spot
     * @returns {number} the distance in pixels
     */
    clearanceOf({ box }) {
        return clearance(this.size, box);
    }

    /**
     * Whether a spot lies on a name.
     *
     * @param {LabelSpot} spot the spot
     * @returns {boolean} true on a name that is placed
     */
    isOnName({ box }) {
        return this.names.some((name) => overlap(box, name) >= COVERED);
    }

    /**
     * Prices a spot that is not good.
     *
     * @param {MapNode} node the node of the name
     * @param {LabelSpot} spot the spot
     * @returns {number} the covered and hidden square pixels, with a surcharge for a line over something
     *     else
     */
    costOf(node, spot) {
        const line = this.isClear(node, spot) ? 0 : LINE_OVER;
        return this.costAmongAll(spot.box) + hiddenArea(this.size, spot.box) + line;
    }

    /**
     * Places a name.
     *
     * @param {LabelSpot} spot its spot
     */
    take({ box, leader }) {
        for (const boxes of [this.taken, this.names, this.around.boxes, this.aboveMarks.boxes]) {
            boxes.push(box);
        }
        if (leader) this.lines.push(leader);
    }
}
