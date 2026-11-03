package de.cayu.cms.core.media.control;

import java.awt.image.BufferedImage;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.util.List;
import java.util.NoSuchElementException;

import io.quarkus.logging.Log;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_FLOAT;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * Writes WebP with the system's libwebp (simple encoding API, called through the Foreign Function API — no Java
 * library, no external program). Photos are encoded lossy, images with transparency lossless (logos stay sharp).
 * Without libwebp (e.g. a development machine without it) WebP is simply not offered; the website then uses
 * JPEG/PNG only. In Docker the library comes from the {@code libwebp7} package.
 */
public final class WebpEncoder {

    private static final float QUALITY = 80f;
    /** Linux (Docker) first, then Homebrew on macOS. */
    private static final List<String> LIBRARIES = List.of("libwebp.so.7", "libwebp.so",
            "/opt/homebrew/lib/libwebp.dylib", "/usr/local/lib/libwebp.dylib");
    private static final Functions FUNCTIONS = load();

    /** size_t WebPEncode[Lossless]RGB[A](const uint8_t* pixels, int width, int height, int stride, [float quality,] uint8_t** output) */
    private record Functions(MethodHandle lossyRgb, MethodHandle losslessRgba, MethodHandle free) {
    }

    private WebpEncoder() {
    }

    public static boolean available() {
        return FUNCTIONS != null;
    }

    /** The image as WebP; null if libwebp is missing or refuses the image (e.g. wider than 16383 px). */
    static byte[] encode(final BufferedImage image, final boolean alpha) {
        if (FUNCTIONS == null) {
            return null;
        }
        final int width = image.getWidth();
        final int height = image.getHeight();
        final int channels = alpha ? 4 : 3;
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment pixels = arena.allocateFrom(JAVA_BYTE, pixels(image, channels));
            final MemorySegment output = arena.allocate(ADDRESS);
            final long size = alpha
                    ? (long) FUNCTIONS.losslessRgba().invokeExact(pixels, width, height, width * channels, output)
                    : (long) FUNCTIONS.lossyRgb().invokeExact(pixels, width, height, width * channels, QUALITY, output);
            if (size == 0) {
                Log.warnf("libwebp could not encode an image of %d x %d px, no WebP", width, height);
                return null;
            }
            final MemorySegment encoded = output.get(ADDRESS, 0);
            try {
                return encoded.reinterpret(size).toArray(JAVA_BYTE);
            } finally {
                FUNCTIONS.free().invokeExact(encoded);
            }
        } catch (final Throwable exception) {
            Log.warn("WebP encoding failed, no WebP for this image", exception);
            return null;
        }
    }

    /** Pixels row by row as R, G, B (and A). */
    private static byte[] pixels(final BufferedImage image, final int channels) {
        final int[] argb = image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
        final byte[] bytes = new byte[argb.length * channels];
        int position = 0;
        for (final int pixel : argb) {
            bytes[position++] = (byte) (pixel >> 16);
            bytes[position++] = (byte) (pixel >> 8);
            bytes[position++] = (byte) pixel;
            if (channels == 4) {
                bytes[position++] = (byte) (pixel >>> 24);
            }
        }
        return bytes;
    }

    private static Functions load() {
        for (final String library : LIBRARIES) {
            try {
                final SymbolLookup lookup = SymbolLookup.libraryLookup(library, Arena.global());
                final Linker linker = Linker.nativeLinker();
                final Functions functions = new Functions(
                        linker.downcallHandle(lookup.findOrThrow("WebPEncodeRGB"),
                                FunctionDescriptor.of(JAVA_LONG, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_FLOAT, ADDRESS)),
                        linker.downcallHandle(lookup.findOrThrow("WebPEncodeLosslessRGBA"),
                                FunctionDescriptor.of(JAVA_LONG, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS)),
                        linker.downcallHandle(lookup.findOrThrow("WebPFree"), FunctionDescriptor.ofVoid(ADDRESS)));
                Log.infof("WebP output with %s", library);
                return functions;
            } catch (final IllegalArgumentException | NoSuchElementException _) {
                // not here — try the next place
            }
        }
        Log.info("libwebp not found — images are offered as JPEG/PNG only");
        return null;
    }
}
