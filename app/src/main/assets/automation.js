// SPDX-FileCopyrightText: © 2020, 2025-2026 Alexandros Theodotou <alex@zrythm.org>
// SPDX-License-Identifier: LicenseRef-ZrythmLicense
// R.Hit adaptation (2026-12-22): operate on equidistant linear nodes, with
// parameter-specific value ranges. See licenses/Zrythm.txt and CREDITS.txt.
function flipCurve(points,low,high,horizontal) {
    const result=points.slice();
    if (!points.length) return result;
    const start=0, end=points.length-1;
    for (let tick=start;tick<=end;tick++) {
        if (horizontal) result[start+(end-tick)]=points[tick];
        else result[tick]=low+high-points[tick];
    }
    return result;
}
