package org.jetbrains.amper.nativecompiler;

import com.oracle.svm.core.annotate.Alias;
import com.oracle.svm.core.annotate.TargetClass;

import java.nio.IntBuffer;

@TargetClass(className = "jdk.internal.jimage.ImageHeader")
final class ImageHeaderOfNewerJdk {
    @Alias
    static native ImageHeaderOfNewerJdk readFrom(IntBuffer buffer);

    @Alias
    native int getMagic();

    @Alias
    native int getMajorVersion();

    @Alias
    native int getMinorVersion();
}
