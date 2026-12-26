// SPDX-License-Identifier: AGPL-3.0-only
// Adapted 2026-12-26 from Session Loops PitchNet / BasicPitchEvidence.cpp
// (PitchNet and HachiTune contributors). See licenses/CREDITS.txt.
// Here the exact 320:147 phase cycle replaces interpolated kernel lookup.
package p.rhit;

final class PitchInput {
    private static final double CUTOFF=.94*147/320;
    private static final int RADIUS=(int)Math.ceil(24/CUTOFF);
    private static final float[][] COEFF=coefficients();

    private static double bessel0(double v){
        double sum=1,term=1;
        for(int k=1;k<50;k++){
            double f=v/(2*k);
            term*=f*f;
            sum+=term;
            if(term<1e-12*sum)break;
        }
        return sum;
    }
    private static float[][] coefficients(){
        float[][] kernels=new float[147][2*RADIUS+1];
        double beta=8.6, normal=bessel0(beta);
        for(int p=0;p<147;p++)for(int k=-RADIUS;k<=RADIUS;k++){
            double d=Math.abs(p/147.0-k), r=d*CUTOFF/24;
            if(r>1)continue;
            double win=bessel0(beta*Math.sqrt(1-r*r))/normal;
            double arg=Math.PI*CUTOFF*d;
            kernels[p][k+RADIUS]=(float)(CUTOFF*win*(arg==0?1:Math.sin(arg)/arg));
        }
        return kernels;
    }
    static void resample(byte[] pcm,float[][] result){
        for(int j=0;j<result.length;j++){
            int base=j*320/147-RADIUS;
            float[] kernel=COEFF[j*320%147];
            double s=0;
            int stop=Math.min(kernel.length,pcm.length/2-base);
            for(int i=Math.max(0,-base);i<stop;i++){
                int pos=2*(base+i);
                s+=((pcm[pos]&255)|(pcm[pos+1]<<8))*kernel[i];
            }
            result[j][0]=(float)(s/32768.0);
        }
    }
}
