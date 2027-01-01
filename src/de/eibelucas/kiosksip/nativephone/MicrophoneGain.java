// SPDX-License-Identifier: Apache-2.0
package de.eibelucas.kiosksip.nativephone;

/** Applies a bounded software gain to signed 16-bit microphone samples. */
final class MicrophoneGain {
    static int limit(int percent){return Math.max(100,Math.min(400,percent));}
    static short apply(short sample,int percent){
        int amplified=(int)Math.round((double)sample*percent/100.0);
        return (short)Math.max(Short.MIN_VALUE,Math.min(Short.MAX_VALUE,amplified));
    }
}
