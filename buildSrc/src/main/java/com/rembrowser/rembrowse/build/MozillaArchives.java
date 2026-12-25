package com.rembrowser.rembrowse.build;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Reads what the build takes out of a Firefox release: the files in its tar, and the entries of its
 * {@code omni.ja} archives. Those are zip files with their table of contents at the front instead of
 * the end, which Gecko reads faster and {@link java.util.zip.ZipFile} can't read at all.
 */
public final class MozillaArchives {

    private static final int BLOCK = 512;
    private static final int END_RECORD = 0x06054b50;
    private static final int TABLE_ENTRY = 0x02014b50;
    private static final int LOCAL_ENTRY = 0x04034b50;

    private MozillaArchives() {
    }

    /** What to do with one file of a tar. */
    public interface FileReader {
        void read(byte[] content) throws IOException;
    }

    /**
     * Hands each file of an unpacked tar that is named in {@code readers} to its reader, and stops
     * reading after the last one: a release holds a hundred megabytes behind the files wanted here.
     */
    public static void readTar(InputStream tar, Map<String, FileReader> readers) throws IOException {
        Map<String, FileReader> left = new HashMap<>(readers);
        byte[] header = new byte[BLOCK];
        while (!left.isEmpty()) {
            if (tar.readNBytes(header, 0, BLOCK) < BLOCK || header[0] == 0) {
                throw new IllegalStateException("The Firefox release has no " + String.join(" and no ", left.keySet()));
            }
            long size = octal(header, 124, 12);
            long padded = (size + BLOCK - 1) / BLOCK * BLOCK;
            FileReader reader = isFile(header) ? left.remove(name(header)) : null;
            if (reader == null) {
                tar.skipNBytes(padded);
            } else {
                byte[] content = tar.readNBytes(Math.toIntExact(size));
                if (content.length < size) {
                    throw new IOException("The Firefox release ends in the middle of " + name(header));
                }
                tar.skipNBytes(padded - size);
                reader.read(content);
            }
        }
    }

    private static boolean isFile(byte[] header) {
        return header[156] == '0' || header[156] == 0;
    }

    private static String name(byte[] header) {
        String name = text(header, 0, 100);
        String prefix = text(header, 257, 5).equals("ustar") ? text(header, 345, 155) : "";
        return prefix.isEmpty() ? name : prefix + "/" + name;
    }

    private static String text(byte[] header, int from, int length) {
        int end = from;
        while (end < from + length && header[end] != 0) end++;
        return new String(header, from, end - from, StandardCharsets.UTF_8);
    }

    private static long octal(byte[] header, int from, int length) {
        String digits = text(header, from, length).trim();
        if (!digits.matches("[0-7]+")) {
            throw new IllegalStateException("The Firefox release isn't a tar this build can read (size \"" + digits + "\")");
        }
        return Long.parseLong(digits, 8);
    }

    /** The entries of a jar whose names {@code wanted} accepts, in the jar's order, unpacked and checked. */
    public static Map<String, byte[]> readJar(byte[] jar, Predicate<String> wanted) {
        ByteBuffer bytes = ByteBuffer.wrap(jar).order(ByteOrder.LITTLE_ENDIAN);
        int end = jar.length - 22;
        while (end >= 0 && bytes.getInt(end) != END_RECORD) end--;
        if (end < 0) {
            throw new IllegalStateException("Not a jar: it has no end record");
        }
        int count = bytes.getShort(end + 10) & 0xffff;
        int at = bytes.getInt(end + 16);
        Map<String, byte[]> entries = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            if (bytes.getInt(at) != TABLE_ENTRY) {
                throw new IllegalStateException("The jar's table of contents is broken at entry " + i);
            }
            int method = bytes.getShort(at + 10) & 0xffff;
            int crc = bytes.getInt(at + 16);
            int packed = bytes.getInt(at + 20);
            int size = bytes.getInt(at + 24);
            int nameLength = bytes.getShort(at + 28) & 0xffff;
            String name = new String(jar, at + 46, nameLength, StandardCharsets.UTF_8);
            int local = bytes.getInt(at + 42);
            at += 46 + nameLength + (bytes.getShort(at + 30) & 0xffff) + (bytes.getShort(at + 32) & 0xffff);
            if (name.endsWith("/") || !wanted.test(name)) {
                continue;
            }
            if (bytes.getInt(local) != LOCAL_ENTRY) {
                throw new IllegalStateException(name + " isn't where the jar says");
            }
            int data = local + 30 + (bytes.getShort(local + 26) & 0xffff) + (bytes.getShort(local + 28) & 0xffff);
            byte[] content = unpack(name, jar, data, packed, size, method);
            CRC32 check = new CRC32();
            check.update(content);
            if ((int) check.getValue() != crc) {
                throw new IllegalStateException(name + " is damaged in the jar");
            }
            entries.put(name, content);
        }
        return entries;
    }

    private static byte[] unpack(String name, byte[] jar, int from, int packed, int size, int method) {
        byte[] content = new byte[size];
        if (method == 0) {
            System.arraycopy(jar, from, content, 0, size);
            return content;
        }
        if (method != 8) {
            throw new IllegalStateException(name + " is packed in a way this build can't read (" + method + ")");
        }
        Inflater inflater = new Inflater(true);
        try {
            inflater.setInput(jar, from, packed);
            int read = 0;
            while (read < size) {
                int more = inflater.inflate(content, read, size - read);
                if (more == 0) {
                    throw new IllegalStateException(name + " is cut short in the jar");
                }
                read += more;
            }
            return content;
        } catch (DataFormatException e) {
            throw new IllegalStateException(name + " is damaged in the jar", e);
        } finally {
            inflater.end();
        }
    }
}
