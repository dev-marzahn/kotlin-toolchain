package org.jetbrains.amper.nativecompiler;

import java.nio.ByteBuffer;

final class ImageAttributes {
    private static final int KINDS_THE_READER_USES = 8;
    private static final int PREVIEW_FLAGS = 8;

    static long[] read(ByteBuffer locations, int offset) {
        long[] valuesByKind = new long[KINDS_THE_READER_USES];
        ByteBuffer remaining = locations.duplicate().position(offset);
        while (remaining.hasRemaining()) {
            int kindAndLength = Byte.toUnsignedInt(remaining.get());
            int kind = kindAndLength >> 3;
            if (kind == 0) break;
            long value = readNumber(remaining, (kindAndLength & 7) + 1);
            if (kind < KINDS_THE_READER_USES) {
                valuesByKind[kind] = value;
            } else if (kind != PREVIEW_FLAGS) {
                throw new IllegalStateException("A class of the JDK has the unknown attribute " + kind);
            }
        }
        return valuesByKind;
    }

    private static long readNumber(ByteBuffer bytes, int length) {
        long number = 0;
        for (int i = 0; i < length; i++) {
            number = number << 8 | Byte.toUnsignedLong(bytes.get());
        }
        return number;
    }
}
