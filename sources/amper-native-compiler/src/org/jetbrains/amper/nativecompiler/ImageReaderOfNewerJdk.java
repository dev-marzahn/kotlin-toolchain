package org.jetbrains.amper.nativecompiler;

import com.oracle.svm.core.annotate.Alias;
import com.oracle.svm.core.annotate.Substitute;
import com.oracle.svm.core.annotate.TargetClass;

import java.io.IOException;
import java.nio.IntBuffer;

@TargetClass(className = "jdk.internal.jimage.BasicImageReader")
final class ImageReaderOfNewerJdk {
    @Alias
    private String name;

    @Substitute
    private ImageHeaderOfNewerJdk readHeader(IntBuffer buffer) throws IOException {
        ImageHeaderOfNewerJdk header = ImageHeaderOfNewerJdk.readFrom(buffer);
        if (header.getMagic() != 0xCAFEDADA) {
            throw new IOException(name + " doesn't contain the classes of a JDK");
        }
        int major = header.getMajorVersion();
        int minor = header.getMinorVersion();
        if (major != 1 || minor > 1) {
            throw new IOException(name + " has the unknown format " + major + "." + minor);
        }
        return header;
    }
}
