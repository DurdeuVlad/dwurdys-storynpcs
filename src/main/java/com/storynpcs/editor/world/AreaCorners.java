package com.storynpcs.editor.world;

import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.editor.form.FormField.FormException;
import com.storynpcs.editor.form.FormText;

import java.util.function.IntFunction;

/** The two corners of an area as an author writes them; an area from bottom to top is written without a height. */
final class AreaCorners {

    private static final double EDGE = 29_999_984;

    private AreaCorners() {}

    static RegionArea around(int x, int z, int reach) {
        return new RegionArea(x - reach, RegionArea.LOWEST, z - reach, x + reach, RegionArea.HIGHEST, z + reach);
    }

    static String written(RegionArea area, boolean first) {
        int x = first ? area.x1() : area.x2();
        int y = first ? area.y1() : area.y2();
        int z = first ? area.z1() : area.z2();
        return area.isWholeHeight() ? x + " " + z : x + " " + y + " " + z;
    }

    /** @return x, y and z */
    static int[] read(String value, boolean wholeHeight) {
        String[] parts = value.trim().split("[\\s,;]+");
        boolean right = parts.length == 3 || wholeHeight && parts.length == 2;
        for (String part : parts) right &= part.matches("-?\\d{1,8}");
        if (!right) throw new FormException(FormText.of(wholeHeight ? "world.region.error.corner_flat" : "world.error.place"));
        IntFunction<Integer> number = at -> (int) Math.max(-EDGE, Math.min(EDGE, Long.parseLong(parts[at])));
        return parts.length == 2 ? new int[] {number.apply(0), 0, number.apply(1)}
                : new int[] {number.apply(0), Math.max(RegionArea.LOWEST, Math.min(RegionArea.HIGHEST, number.apply(1))), number.apply(2)};
    }

    /** The area with one of its corners somewhere else. */
    static RegionArea moved(RegionArea before, int[] corner, boolean first) {
        boolean whole = before.isWholeHeight();
        return first ? new RegionArea(corner[0], whole ? before.y1() : corner[1], corner[2],
                before.x2(), before.y2(), before.z2())
                : new RegionArea(before.x1(), before.y1(), before.z1(),
                corner[0], whole ? before.y2() : corner[1], corner[2]);
    }

    static RegionArea withHeight(RegionArea area, boolean whole, int from, int to) {
        return new RegionArea(area.x1(), whole ? RegionArea.LOWEST : from, area.z1(), area.x2(), whole ? RegionArea.HIGHEST : to, area.z2());
    }
}
