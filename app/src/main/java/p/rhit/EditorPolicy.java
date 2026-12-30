// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

/** Avoid restarting a renderer which crashed on this installation. */
final class EditorPolicy {
    enum Reason { NONE, MISSING, INCOMPATIBLE, CRASHED }
    static String key(String name,String version,long installed){
        return name+"/"+version+"/"+installed;
    }
    static Reason check(int api,String abi,String name,String version,long installed,String failed){
        if(name==null||name.isEmpty())return Reason.MISSING;
        if(key(name,version,installed).equals(failed))return Reason.CRASHED;
        // Two independent launches of this exact AOSP x86_64 build crashed
        // in Chromium. Don't disable other packages, architectures or versions.
        if(api==35&&"x86_64".equals(abi)&&"com.android.webview".equals(name)
                &&"124.0.6367.219".equals(version))return Reason.INCOMPATIBLE;
        return Reason.NONE;
    }
}
