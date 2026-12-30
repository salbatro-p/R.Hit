// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;
import static p.rhit.EditorPolicy.Reason.*;

public final class EditorPolicyTest {
    public static void main(String[] args){
        String pkg="com.android.webview", version="124.0.6367.219";
        assert EditorPolicy.check(26,"x86",null,null,0,"")==MISSING;
        assert EditorPolicy.check(35,"x86_64",pkg,version,100,"")==INCOMPATIBLE;
        assert EditorPolicy.check(35,"arm64-v8a",pkg,version,100,"")==NONE;
        assert EditorPolicy.check(30,"x86_64",pkg,version,100,"")==NONE;
        assert EditorPolicy.check(35,"x86_64","different.provider",version,100,"")==NONE;
        assert EditorPolicy.check(35,"x86_64",pkg,"125.0",100,"")==NONE;
        String failed=EditorPolicy.key(pkg,"125.0",100);
        assert EditorPolicy.check(35,"arm64-v8a",pkg,"125.0",100,failed)==CRASHED;
        assert EditorPolicy.check(35,"arm64-v8a",pkg,"125.0",101,failed)==NONE;
        assert EditorPolicy.check(35,"arm64-v8a",pkg,"126.0",100,failed)==NONE;
        assert EditorPolicy.check(35,"arm64-v8a","other", "125.0",100,failed)==NONE;
        System.out.println("Editor selection passed: missing provider, incompatible build, crash memory, provider changes and working ARM builds");
    }
}
