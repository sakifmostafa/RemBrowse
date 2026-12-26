package com.rembrowser.rembrowse.build;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Finds the methods of an APK that need more registers than most instructions can name. R8 copies
 * values down to the ones they can, and it once left such a copy out without a word: the function of
 * the whole screen read another value for "in the small window of a video", and none of its dialogs
 * opened any more. Only the release build had it, and the tests run the code before R8, so the build
 * stops at a method of that size (see publishApk in app/build.gradle.kts). Splitting it helps: what
 * a composable draws in a scope of its own is a method of its own.
 */
public final class DexRegisters {

    /** Instructions name a register in 4 or 8 bits, but for the ones that copy or take a row of them. */
    public static final int MOST = 256;

    private static final int DEX = 0x0a786564;

    private DexRegisters() {
    }

    /** The methods with more than {@code most} registers, as {@code com/example/Type.method (263 registers)}. */
    public static List<String> above(File apk, int most) throws IOException {
        List<String> found = new ArrayList<>();
        boolean any = false;
        try (ZipFile zip = new ZipFile(apk)) {
            for (ZipEntry entry : Collections.list(zip.entries())) {
                if (entry.getName().matches("classes\\d*\\.dex")) {
                    any = true;
                    try (InputStream dex = zip.getInputStream(entry)) {
                        found.addAll(above(dex.readAllBytes(), most));
                    }
                }
            }
        }
        if (!any) {
            throw new IllegalStateException(apk.getName() + " has no code in it");
        }
        return found;
    }

    /** The same for one {@code .dex} file. */
    public static List<String> above(byte[] dex, int most) {
        ByteBuffer bytes = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN);
        if (dex.length < 0x70 || bytes.getInt(0) != DEX) {
            throw new IllegalStateException("Not a .dex file");
        }
        List<String> found = new ArrayList<>();
        int classes = bytes.getInt(0x60);
        int firstClass = bytes.getInt(0x64);
        for (int i = 0; i < classes; i++) {
            int members = bytes.getInt(firstClass + 32 * i + 24);
            if (members == 0) {
                continue;
            }
            bytes.position(members);
            int fields = number(bytes) + number(bytes);
            int[] methods = {number(bytes), number(bytes)};
            for (int n = 0; n < 2 * fields; n++) {
                number(bytes);
            }
            for (int count : methods) {
                int method = 0;
                for (int n = 0; n < count; n++) {
                    method += number(bytes);
                    number(bytes);
                    int code = number(bytes);
                    int registers = code == 0 ? 0 : bytes.getShort(code) & 0xffff;
                    if (registers > most) {
                        found.add(name(bytes, method) + " (" + registers + " registers)");
                    }
                }
            }
        }
        return found;
    }

    private static String name(ByteBuffer dex, int method) {
        int at = dex.getInt(0x5c) + 8 * method;
        int type = dex.getInt(dex.getInt(0x44) + 4 * (dex.getShort(at) & 0xffff));
        // A class is written Lcom/example/Type;
        String owner = string(dex, type);
        return owner.substring(1, owner.length() - 1) + "." + string(dex, dex.getInt(at + 4));
    }

    private static String string(ByteBuffer dex, int index) {
        ByteBuffer text = dex.duplicate();
        text.position(dex.getInt(dex.getInt(0x3c) + 4 * index));
        number(text);
        int from = text.position();
        int end = from;
        while (dex.get(end) != 0) end++;
        return new String(dex.array(), from, end - from, StandardCharsets.UTF_8);
    }

    /** The number at the buffer's place, seven bits to a byte with the lowest first (DEX's uleb128). */
    private static int number(ByteBuffer bytes) {
        int value = 0;
        for (int shift = 0; ; shift += 7) {
            byte next = bytes.get();
            value |= (next & 0x7f) << shift;
            if (next >= 0) {
                return value;
            }
        }
    }
}
