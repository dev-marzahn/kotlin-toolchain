package org.jetbrains.amper.nativecompiler;

import com.oracle.svm.core.annotate.Substitute;
import com.oracle.svm.core.annotate.TargetClass;

@TargetClass(className = "jdk.internal.jrtfs.SystemImage")
final class SystemImageOfJavaHome {
    @Substitute
    private static String findHome() {
        return System.getProperty("java.home");
    }
}
