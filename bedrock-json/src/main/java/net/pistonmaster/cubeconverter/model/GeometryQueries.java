/*
 * This file is part of ViaFabricPlus Bedrock - https://github.com/ViaVersionAddons/viafabricplus-bedrock
 * Copyright (C) 2021-2026 the original authors
 *                         - Florian Reuth <git@florianreuth.de>
 *                         - RK_01/RaphiMC
 * Copyright (C) 2023-2026 ViaVersion and contributors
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

package net.pistonmaster.cubeconverter.model;

import net.pistonmaster.cubeconverter.model.element.Bone;
import net.pistonmaster.cubeconverter.model.element.GeometryBounds;
import net.pistonmaster.cubeconverter.model.impl.bedrock.BedrockGeometryModel;
import net.pistonmaster.cubeconverter.util.element.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Native model coordinates before animation or display transforms. */
public final class GeometryQueries {
    private GeometryQueries() {}

    public static Map<String, Pivot> pivots(BedrockGeometryModel geometry) {
        final Map<String, Pivot> pivots = new HashMap<>();
        for (final var bone : geometry.bones()) {
            final var pivot = bone.getPivot();
            pivots.put(nativeName(bone.getName()), new Pivot(pivot.getX(), pivot.getY(), pivot.getZ()));
        }
        return Map.copyOf(pivots);
    }

    /** Native locator offsets are relative to the owning bone's rest pivot in model coordinates. */
    public static Map<String, Pivot> locatorOffsets(BedrockGeometryModel geometry) {
        final Map<String, Pivot> offsets = new HashMap<>();
        for (final var bone : geometry.bones()) {
            final var pivot = bone.getPivot();
            bone.getGeometry().locators().forEach((name, locator) -> {
                final var offset = locator.offset().subtract(pivot);
                offsets.putIfAbsent(nativeName(name), new Pivot(offset.getX(), offset.getY(), offset.getZ()));
            });
        }
        return Map.copyOf(offsets);
    }

    /** Unlike the default pivot query, bone_origin measures Y down from model height 24. */
    public static Vec3 origin(final Bone bone) {
        final var pivot = bone.getPivot();
        return new Vec3(pivot.getX(), 24 - pivot.getY(), pivot.getZ());
    }

    /** Bedrock stores the rest rotation in radians and converts back to degrees for Molang. */
    public static Vec3 rotation(final Bone bone) {
        final var rotation = bone.getRotation().clone();
        rotation.scale((float) Math.PI / 180);
        rotation.scale(180 / (float) Math.PI);
        return rotation;
    }

    /** The bone-local box includes the pivot and any inflation, before rotation. */
    public static GeometryBounds bounds(final Bone bone) {
        final var bounds = GeometryBounds.cubes(List.of(bone));
        if (bounds == null) return new GeometryBounds(0, 0, 0, 0, 0, 0);
        final var pivot = bone.getPivot();
        return new GeometryBounds(
                Math.min(0, bounds.minX() - pivot.getX()), Math.min(0, pivot.getY() - bounds.maxY()),
                Math.min(0, bounds.minZ() - pivot.getZ()), Math.max(0, bounds.maxX() - pivot.getX()),
                Math.max(0, pivot.getY() - bounds.minY()), Math.max(0, bounds.maxZ() - pivot.getZ()));
    }

    private static String nativeName(final String name) {
        final char[] characters = name.toCharArray();
        for (int i = 0; i < characters.length; i++)
            if (characters[i] >= 'A' && characters[i] <= 'Z') characters[i] += 'a' - 'A';
        return new String(characters);
    }

    public static float pivot(final Map<String, Pivot> pivots, final List<?> arguments) {
        if (arguments.size() != 2 || !(arguments.get(0) instanceof String name)) return 0;
        final Pivot pivot = pivots.get(name);
        if (pivot == null) return 0;
        final Object argument = arguments.get(1);
        final int axis;
        if (argument instanceof Number number) {
            final float value = number.floatValue();
            // Native converts float to signed 64-bit, then tests the low unsigned 32 bits.
            axis = Float.isNaN(value) || value >= 0x1p63F || value < -0x1p63F ? 0 : (int) (long) value;
        } else if (argument instanceof String axisName) {
            axis = switch (axisName) {
                case "x" -> 0;
                case "y" -> 1;
                case "z" -> 2;
                default -> -1;
            };
        } else {
            return 0;
        }
        return switch (axis) {
            case 0 -> pivot.x();
            case 1 -> pivot.y();
            case 2 -> pivot.z();
            default -> 0;
        };
    }

    public record Pivot(float x, float y, float z) {
    }
}
