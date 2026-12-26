package com.storynpcs.client.render;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * Finds pictures of mobs that Minecraft has moved since 1.21.1, such as {@code fox/snow_fox.png}, now
 * {@code fox/fox_snow.png}. Worlds from older versions and imports from CustomNPCs still name the old place.
 */
public final class MovedTextures {
    private static final String FOLDER = "textures/entity/";
    private static final String PNG = ".png";
    private static final Map<String, String> OTHERS = Map.of(
            "guardian_elder", "guardian/guardian_elder",
            "phantom_eyes", "phantom/phantom_eyes",
            "spider_eyes", "spider/spider_eyes",
            "turtle/big_sea_turtle", "turtle/turtle",
            "sheep/sheep_fur", "sheep/sheep_wool",
            "armorstand/wood", "armorstand/armorstand",
            "cow/red_mooshroom", "cow/mooshroom_red",
            "cow/brown_mooshroom", "cow/mooshroom_brown");

    private MovedTextures() {
    }

    /** The picture itself, or the one that has taken its place; the given name when there is neither. */
    public static Identifier find(Identifier texture) {
        return find(texture, id -> Minecraft.getInstance().getResourceManager().getResource(id).isPresent());
    }

    /** The picture that a young mob wears instead: since 26.1 young mobs have a body and a picture of their own. */
    static Identifier forYoung(Identifier texture) {
        Identifier young = texture.withPath(path -> path.endsWith(PNG)
                ? path.substring(0, path.length() - PNG.length()) + "_baby" + PNG : path);
        return Minecraft.getInstance().getResourceManager().getResource(young).isPresent() ? young : texture;
    }

    static Identifier find(Identifier texture, Predicate<Identifier> exists) {
        String path = texture.getPath();
        if (exists.test(texture) || !texture.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)
                || !path.startsWith(FOLDER) || !path.endsWith(PNG)) {
            return texture;
        }
        for (String name : newNames(path.substring(FOLDER.length(), path.length() - PNG.length()))) {
            Identifier moved = Identifier.withDefaultNamespace(FOLDER + name + PNG);
            if (exists.test(moved)) return moved;
        }
        return texture;
    }

    private static Set<String> newNames(String old) {
        Set<String> names = new LinkedHashSet<>();
        if (OTHERS.containsKey(old)) names.add(OTHERS.get(old));
        int slash = old.lastIndexOf('/');
        String mob = slash < 0 ? old : old.substring(0, slash);
        String look = slash < 0 ? old : old.substring(slash + 1);
        if (look.equals(mob)) {
            names.add(mob + "/" + mob);
            names.add(mob + "/" + mob + "_temperate");
        } else {
            names.add(mob + "/" + mob + "_" + look);
            names.add(mob + "/" + mob + "_" + look.replace("_" + mob, ""));
        }
        return names;
    }
}
