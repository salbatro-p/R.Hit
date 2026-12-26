// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;
import static p.rhit.Dsp.*;

final class Spectrum {
    static void fft(double[] a,double[] b,boolean inverse) {
        int n=a.length;
        for(int i=1,j=0;i<n;i++) {
            int k=n/2;
            while((j&k)!=0) { j^=k; k>>=1; }
            j^=k;
            if(i<j) {
                double v=a[i]; a[i]=a[j]; a[j]=v;
                v=b[i]; b[i]=b[j]; b[j]=v;
            }
        }
        for(int span=2;span<=n;span*=2) {
            double angle=(inverse?TAU:-TAU)/span, c=Math.cos(angle), s=Math.sin(angle);
            for(int i=0;i<n;i+=span) {
                double x=1,y=0;
                for(int j=i;j<i+span/2;j++) {
                    int k=j+span/2;
                    double r=a[k]*x-b[k]*y, t=a[k]*y+b[k]*x;
                    a[k]=a[j]-r; b[k]=b[j]-t; a[j]+=r; b[j]+=t;
                    double u=x*c-y*s; y=x*s+y*c; x=u;
                }
            }
        }
        if(inverse) for(int i=0;i<n;i++) { a[i]/=n; b[i]/=n; }
    }

}
