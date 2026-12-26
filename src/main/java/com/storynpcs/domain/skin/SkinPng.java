package com.storynpcs.domain.skin;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/** A skin as a PNG file: what is accepted, and how a painted one is written. */
public final class SkinPng {

    /** Far more than a skin of the largest size needs. */
    public static final int MAX_BYTES = 256 * 1024;
    /** Twice as detailed as the skins of the game. */
    public static final int MAX_SIZE = 128;

    private static final byte[] SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final byte[] HEADER = "IHDR".getBytes(StandardCharsets.US_ASCII);

    private SkinPng() {}

    /** @return why {@code file} cannot be a skin, or empty when it can */
    public static Optional<String> problem(byte[] file) {
        if (file == null || file.length < 33) return Optional.of("it is not a PNG picture");
        if (file.length > MAX_BYTES) {
            return Optional.of("the file is larger than " + MAX_BYTES / 1024 + " KB");
        }
        if (!Arrays.equals(SIGNATURE, Arrays.copyOf(file, SIGNATURE.length))
                || !Arrays.equals(HEADER, Arrays.copyOfRange(file, 12, 16))) {
            return Optional.of("it is not a PNG picture");
        }
        ByteBuffer size = ByteBuffer.wrap(file, 16, 8);
        int width = size.getInt();
        int height = size.getInt();
        if (!isSkinSize(width, height)) {
            return Optional.of("it is " + width + "x" + height + " pixels, a skin is 64x64 (or 64x32, or 128x128)");
        }
        return Optional.empty();
    }

    public static boolean isSkinSize(int width, int height) {
        return width == 64 && (height == 64 || height == 32) || width == MAX_SIZE && height == MAX_SIZE;
    }

    /** Writes a square picture; the pixels are ARGB, row by row. */
    public static byte[] encode(int size, int[] argb) {
        ByteBuffer rows = ByteBuffer.allocate(size * (size * 4 + 1));
        for (int y = 0; y < size; y++) {
            rows.put((byte) 0);
            for (int x = 0; x < size; x++) rows.putInt(Integer.rotateLeft(argb[y * size + x], 8));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(SIGNATURE);
        chunk(out, "IHDR", ByteBuffer.allocate(13).putInt(size).putInt(size)
                .put(new byte[] {8, 6, 0, 0, 0}).array());
        chunk(out, "IDAT", deflate(rows.array()));
        chunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static byte[] deflate(byte[] data) {
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try {
            deflater.setInput(data);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer));
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    private static void chunk(ByteArrayOutputStream out, String type, byte[] data) {
        byte[] body = ByteBuffer.allocate(4 + data.length)
                .put(type.getBytes(StandardCharsets.US_ASCII)).put(data).array();
        CRC32 crc = new CRC32();
        crc.update(body);
        out.writeBytes(ByteBuffer.allocate(4).putInt(data.length).array());
        out.writeBytes(body);
        out.writeBytes(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
    }
}
