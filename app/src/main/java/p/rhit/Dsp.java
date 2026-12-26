// SPDX-License-Identifier: GPL-3.0-or-later
// Java ports, source revisions and full credits in assets/licenses/CREDITS.txt
package p.rhit;

final class Dsp {
    static final int SR = 48000;
    static final double TAU = 2 * Math.PI;
    static double clip(double x) { return Math.min(1, Math.max(-1, x)); }

    // Ardour mono-in stereo-out, -3 dB centre.
    static double pan(double x) { return x * (-0.831783138 * x + 1.831783138); }

    // MAGDA fadeGain, Conceptual Machines.
    static double fade(double x, int shape) {
        x = Math.min(1, Math.max(x, 0));
        double a = x * Math.PI / 2;
        switch (shape) {
            case 1: return Math.sin(a);
            case 2: return 1 - Math.cos(a);
            case 3: return (1-x) * (1-Math.cos(a)) + x * Math.sin(a);
            default: return x;
        }
    }

    // LMMS Oscillator (triangle, Moog saw, exponential), Bespoke Synth
    // softened saw with 12% falling edge, plus R.Hit's electric keys.
    static double wave(int type, double phase) {
        double p = phase - Math.floor(phase);
        switch (type) {
            case 1: return p <= .25 ? 4*p : p <= .75 ? 2-4*p : 4*p-4;
            case 2: return p < .5 ? 4*p-1 : 1-2*p;
            case 3:
                if (p > .5) p = 1-p;
                return -1 + 8*p*p;
            case 4: return p < .88 ? 2*p/.88-1 : 1-2*(p-.88)/.12;
            case 5: return Math.sin(TAU*p) * .76 + .18*Math.sin(2*TAU*p) + .06*Math.sin(3*TAU*p);
            default: return Math.sin(TAU*p);
        }
    }

    static final class Tune {
        private final double[] data = new double[4096];
        private final int mask;
        private int head, last = -1;
        private double error, ratio=1, phase;
        private double span=960, targetSpan=960;
        private int cycles;
        volatile double frequency;

        final Tonus glide;
        Tune(int mask) { this(mask,20,6,.1); }
        Tune(int mask,double speed,double flex,double human) {
            this.mask=mask;glide=new Tonus(speed,flex,human);
        }

        // Adapted from x42 fat1.lv2 Retuner (Fons Adriaensen).
        double correction(double hz) {
            double oct = Math.log(hz/440) / Math.log(2), best = 1, delta = 0;
            int note = -1;
            for (int i=0; i<12; i++) {
                if ((mask & (1<<i)) == 0) continue;
                double d = oct - (i-9)/12.0;
                d -= Math.floor(d+.5);
                double distance = Math.abs(d) - (i==last ? .004 : 0);
                if (distance < best) { best = distance; delta = d; note = i; }
            }
            error = note == last ? error + .5*(delta-error) : delta;
            last = note;
            return Math.pow(2, -error);
        }

        // Normalised correlation on a decimated window. Select the first
        // strong peak to avoid choosing a multiple of the fundamental.
        private double detect() {
            double peak = 0, prev = 0, prev2 = 0, lag = 0;
            for (int k=10; k<=172; k++) {
                double xy=0, xx=0, yy=0;
                for (int j=0; j<240; j++) {
                    int at = head-1-4*j;
                    double x=data[at&4095], y=data[(at-4*k)&4095];
                    xx+=x*x; yy+=y*y; xy+=x*y;
                }
                if (xx < .002) return 0;
                double score = xy / Math.sqrt(xx*yy + 1e-14);
                if (k>11 && prev>prev2 && prev>=score && prev>peak) {
                    peak=prev;
                    lag=k-1 + .5*(prev2-score)/(prev2-2*prev+score);
                    if (peak>.9) break;
                }
                prev2=prev; prev=score;
            }
            return peak>.68 ? SR/(4*lag) : 0;
        }
        private double tap(double p) {
            double pos = head-2-p*span;
            int a = (int)Math.floor(pos);
            return data[a&4095] + (pos-a)*(data[(a+1)&4095]-data[a&4095]);
        }
        double tick(double x, double amount) {
            data[head] = x;
            head = (head+1)&4095;
            if ((head&511)==0) {
                frequency = detect();
                if(frequency==0){last=-1;glide.frame(-1,0);}
                else {
                    // Put the two crossfade reads an integer number of pitch
                    // periods apart. Hysteresis avoids jumping at a boundary.
                    double periods=480*frequency/SR;
                    if(cycles==0 || Math.abs(periods-cycles)>.65)
                        cycles=Math.max(1,(int)Math.round(periods));
                    targetSpan=Math.min(3200,2*cycles*SR/frequency);
                    correction(frequency);
                    glide.frame(last,-1200*error);
                }
            }
            if((head&15)==0)ratio=Math.pow(2,amount*glide.glide/1200);
            glide.tick();
            span+=.0015*(targetSpan-span);
            phase += (1-ratio)/span;
            phase -= Math.floor(phase);
            double b = phase<.5 ? phase+.5 : phase-.5;
            double mix = .5-.5*Math.cos(phase*TAU);
            return tap(phase)*mix + tap(b)*(1-mix);
        }
    }
}
