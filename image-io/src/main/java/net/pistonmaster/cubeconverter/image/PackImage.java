/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2023-2026 RK_01/RaphiMC and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package net.pistonmaster.cubeconverter.image;

import net.pistonmaster.cubeconverter.resource.TextureSet;
import net.pistonmaster.cubeconverter.resource.TgaTexture;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/** Decodes on demand and keeps original PNG bytes unless the caller requests a fresh encoding. */
public final class PackImage {
    private static final byte[] PNG = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
    private final byte[] bytes;
    private final String format;
    private final long maxPixels;
    private BufferedImage image;

    public PackImage(byte[] bytes, String format, long maxPixels) {
        this.bytes = bytes;
        this.format = format;
        this.maxPixels = maxPixels;
    }

    /** TGA has no mandatory signature, so it needs a filename extension. */
    public static String format(String path, byte[] bytes) {
        if (bytes.length > PNG.length && Arrays.equals(bytes, 0, PNG.length, PNG, 0, PNG.length)) return "png";
        if (bytes.length >= 3 && bytes[0] == -1 && bytes[1] == -40 && bytes[2] == -1) return "jpg";
        return path.endsWith(".tga") ? "tga" : null;
    }

    /** Classic rendering only needs color, even when a PBR channel is missing or corrupt. */
    public static BufferedImage materialColor(TextureSet.Resolved set, long maxPixels) throws IOException {
        if (set.definition().color() instanceof TextureSet.Image image)
            return materialImage(set, image, 3, maxPixels);
        var rgba = ((TextureSet.Uniform) set.definition().color()).channels();
        var color = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        color.setRGB(0, 0, rgba.get(3) << 24 | rgba.get(0) << 16 | rgba.get(1) << 8 | rgba.get(2));
        return color;
    }

    /** Decode all referenced images before exposing a usable material. Uniform channels need no image. */
    public static Map<TextureSet.Image, BufferedImage> materialImages(TextureSet.Resolved set, long maxPixels) throws IOException {
        var images = new LinkedHashMap<TextureSet.Image, BufferedImage>();
        var definition = set.definition();
        loadLayer(images, set, definition.color(), 3, maxPixels);
        loadLayer(images, set, definition.normal(), 3, maxPixels);
        loadLayer(images, set, definition.heightmap(), 1, maxPixels);
        loadLayer(images, set, definition.metalnessEmissiveRoughness(), 3, maxPixels);
        loadLayer(images, set, definition.metalnessEmissiveRoughnessSubsurface(), 4, maxPixels);
        return Map.copyOf(images);
    }

    private static void loadLayer(Map<TextureSet.Image, BufferedImage> images, TextureSet.Resolved set,
                                  TextureSet.Channel channel, int minChannels, long maxPixels) throws IOException {
        if (channel instanceof TextureSet.Image image)
            images.put(image, materialImage(set, image, minChannels, maxPixels));
    }

    private static BufferedImage materialImage(TextureSet.Resolved set, TextureSet.Image image,
                                               int minChannels, long maxPixels) throws IOException {
        try {
            var texture = set.texture(image);
            if (texture == null) throw new IOException("Missing texture " + set.imagePath(image));
            return decodeLayer(texture.path(), texture.bytes(), minChannels, maxPixels);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid material image " + image.name(), invalid);
        }
    }

    private static BufferedImage decodeLayer(String path, byte[] data, int minChannels, long maxPixels) throws IOException {
        String format = format(path, data);
        if (format == null) throw new IOException("Unknown image format for " + path);
        var decoded = new PackImage(data, format, maxPixels).decode();
        int channels = decoded.channels();
        if (minChannels == 1 ? channels != 1 : channels < minChannels || channels > 4)
            throw new IOException("Invalid channel count for " + path);
        return decoded.image();
    }

    public synchronized BufferedImage image() throws IOException {
        if (image == null) image = decode().image();
        return image;
    }

    private record Decoded(BufferedImage image, int channels) {}

    private Decoded decode() throws IOException {
        if ("tga".equals(format)) {
            var texture = TgaTexture.read(bytes, maxPixels);
            var result = new BufferedImage(texture.width(), texture.height(), BufferedImage.TYPE_INT_ARGB);
            result.setRGB(0, 0, texture.width(), texture.height(), texture.argb(), 0, texture.width());
            return new Decoded(result, texture.channels());
        }
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Unrecognized image");
            var reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || (long) width * height > maxPixels)
                    throw new IllegalArgumentException("Image dimensions " + width + "x" + height + " exceed the decoding limit");
                var result = reader.read(0);
                return new Decoded(result, result.getColorModel().getNumComponents());
            } finally {
                reader.dispose();
            }
        }
    }

    public byte[] png(boolean reencode) throws IOException {
        return !reencode && "png".equals(format) ? bytes : png(image());
    }

    public static byte[] png(BufferedImage image) throws IOException {
        var result = new ByteArrayOutputStream();
        try (var out = new MemoryCacheImageOutputStream(result)) {
            if (!ImageIO.write(image, "png", out)) throw new IOException("No PNG writer");
        }
        return result.toByteArray();
    }
}
