/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 * Copyright Luis Ángel Almazán and the Cantus contributors.
 * R.Hit Java adaptation of cantus-dsp/src/fragor_gate.rs, double, 48 kHz.
 */
package p.rhit;

final class Gate {
    private final double fall = Math.exp(-1.0 / 1920), attack = Math.exp(-1.0 / 48),
        release = Math.exp(-1.0 / 2880);
    private double env, gain;
    private int hold;
    private boolean open;

    double tick(double level, double threshold) {
        env = level > env ? level : env * fall;
        if (env < 1e-20) env = 0;
        if (env >= threshold) {
            open = true;
            hold = 1440;
        } else if (open && env < threshold * 0.5011872336) {
            if (hold > 0) hold--;
            else open = false;
        }
        double target = open ? 1 : 0;
        gain = target + (gain - target) * (open ? attack : release);
        if (Math.abs(gain - target) < 1e-6) gain = target;
        return gain;
    }
}
