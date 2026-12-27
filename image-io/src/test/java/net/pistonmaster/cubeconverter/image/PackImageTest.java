package net.pistonmaster.cubeconverter.image;

import net.pistonmaster.cubeconverter.resource.PackFiles;
import net.pistonmaster.cubeconverter.resource.PackResources;
import net.pistonmaster.cubeconverter.resource.TextureSet;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PackImageTest {
    @Test
    void classicColorIgnoresAuxiliaryImagesButNeverRetriesAnotherColorFormat() throws Exception {
        var files = new HashMap<String, byte[]>();
        var color = new TextureSet.Image("color");
        var normal = new TextureSet.Image("normal");
        files.put("textures/color.tga", new byte[]{1, 2});
        files.put("textures/color.png", PackImage.png(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)));
        var set = new TextureSet.Resolved(new TextureSet(color, normal, null, null, null),
                new PackResources.Layer("pack", PackFiles.of(files)), "textures/test.texture_set.json");
        assertThrows(IOException.class, () -> PackImage.materialImages(set, 1));
        assertThrows(IOException.class, () -> PackImage.materialColor(set, 1));
        files.remove("textures/color.tga");
        assertNotNull(PackImage.materialColor(set, 1));
        assertThrows(IOException.class, () -> PackImage.materialImages(set, 1));
        files.put("textures/normal.png", new byte[]{1, 2});
        assertNotNull(PackImage.materialColor(set, 1));
        assertThrows(IOException.class, () -> PackImage.materialImages(set, 1));
        files.put("textures/normal.png", PackImage.png(new BufferedImage(1, 1, BufferedImage.TYPE_BYTE_GRAY)));
        assertThrows(IOException.class, () -> PackImage.materialImages(set, 1));
        files.put("textures/normal.png", files.get("textures/color.png"));
        assertNotNull(PackImage.materialImages(set, 1).get(color));

        var badPath = new TextureSet.Resolved(new TextureSet(color, new TextureSet.Image("./normal"), null, null, null),
                set.layer(), set.path());
        assertNotNull(PackImage.materialColor(badPath, 1));
        assertThrows(IOException.class, () -> PackImage.materialImages(badPath, 1));
    }

    @Test
    void preservesEncodedPngAndChecksDimensionsBeforeDecoding() throws Exception {
        var source = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
        source.setRGB(1, 0, 0x80884422);
        var bytes = PackImage.png(source);
        var image = new PackImage(bytes, PackImage.format("icon", bytes), 2);
        assertSame(bytes, image.png(false));
        assertEquals(0x80884422, image.image().getRGB(1, 0));
        assertThrows(IllegalArgumentException.class, () -> new PackImage(bytes, "png", 1).image());
    }

    @Test
    void hexadecimalArgbAndArrayRgbaProduceTheSameMaterialPixel() throws Exception {
        for (String value : new String[]{"\"#8001aaFF\"", "[1,170,255,128]"}) {
            var json = """
                    {"format_version":"1.21.30","minecraft:texture_set":{"color":%s}}
                    """.formatted(value);
            var pack = new PackResources.Layer("pack", PackFiles.of(Map.of(
                    "textures/tint.texture_set.json", json.getBytes(StandardCharsets.UTF_8))));
            var set = new PackResources(List.of(pack), "1.26.70", problem -> fail(problem.toString())).textureSet("textures/tint");
            assertEquals(0x8001aaff, PackImage.materialColor(set, 1).getRGB(0, 0));
        }
    }

    @Test
    void subsurfaceMapsRequireAnAuthoredAlphaChannelEvenWhenDecodedToArgb() throws Exception {
        var files = new HashMap<String, byte[]>();
        var definition = new TextureSet(new TextureSet.Uniform(List.of(0, 255, 255, 255)),
                null, null, null, new TextureSet.Image("surface"));
        var set = new TextureSet.Resolved(definition,
                new PackResources.Layer("pack", PackFiles.of(files)), "textures/test.texture_set.json");
        files.put("textures/surface.tga", new byte[]{0, 0, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 1, 0, 24, 32, 3, 2, 1});
        assertThrows(IOException.class, () -> PackImage.materialImages(set, 1));
        assertEquals(0xff00ffff, PackImage.materialColor(set, 1).getRGB(0, 0));
        files.put("textures/surface.tga", new byte[]{0, 0, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 1, 0, 32, 40, (byte) 128, 3, 2, 1, 4});
        assertEquals(0x04010203, PackImage.materialImages(set, 1)
                .get(new TextureSet.Image("surface")).getRGB(0, 0));
    }

    @Test
    void sharingAnImageReferenceDoesNotSkipColorChannelValidation() throws Exception {
        var image = new TextureSet.Image("shared");
        var definition = new TextureSet(image, null, image, null, null);
        var gray = new byte[]{0, 0, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 1, 0, 8, 32, 42};
        var layer = new PackResources.Layer("pack", PackFiles.of(Map.of("textures/shared.tga", gray)));
        var set = new TextureSet.Resolved(definition, layer, "textures/test.texture_set.json");
        assertThrows(IOException.class, () -> PackImage.materialColor(set, 1));
        assertThrows(IOException.class, () -> PackImage.materialImages(set, 1));

        var white = new TextureSet.Uniform(List.of(255, 255, 255, 255));
        var height = new TextureSet.Resolved(new TextureSet(white, null, image, null, null), layer, set.path());
        assertEquals(0xff2a2a2a, PackImage.materialImages(height, 1).get(image).getRGB(0, 0));
    }
}
