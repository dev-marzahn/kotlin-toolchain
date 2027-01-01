package org.jetbrains.amper.nativecompiler;

import com.oracle.svm.core.annotate.Substitute;
import com.oracle.svm.core.annotate.TargetClass;

import java.nio.ByteBuffer;

@TargetClass(className = "jdk.internal.jimage.ImageLocation")
final class ImageLocationOfNewerJdk {
    @Substitute
    static long[] decompress(ByteBuffer locations, int offset) {
        return ImageAttributes.read(locations, offset);
    }
}
