/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 * Copyright Luis Ángel Almazán and the Cantus contributors.
 * R.Hit Java adaptation of Tonus retune_coefficient and flex_gain,
 * with cent-domain glide for the R.Hit time-domain shifter.
 */
package p.rhit;

final class Tonus {
    final double speed,flex,human;
    double step,glide,target;
    int age,previous=-1;
    Tonus(double speed,double flex,double human) {
        this.speed=speed;this.flex=flex;this.human=human;
    }
    static double flexGain(double cents,double flex){
        if(flex<=0)return 1;
        double x=Math.min(1,Math.max(0,(cents-flex*.5)/(flex*.5)));
        return x*x*(3-2*x);
    }
    void frame(int note,double cents){
        age=note<0 || note!=previous ? 0 : Math.min(Dsp.SR,age+512);
        previous=note;
        double ramp=Math.min(1,Math.max(0,(age/(double)Dsp.SR-.12)/.3));
        double ms=speed+human*400*ramp;
        step=ms<=0 ? 1 : 1-Math.exp(-3/(ms*.001*Dsp.SR));
        target=note<0?0:cents*flexGain(Math.abs(cents),flex);
        if(note<0)glide=0;
    }
    double tick(){
        glide+=step*(target-glide);
        return glide;
    }
}
