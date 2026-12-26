package com.storynpcs.editor.npc;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;

import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.IntStream;

/**
 * What an author can choose about the look of a Minecraft mob without knowing its entity data: the
 * breed of a cat, the color of a sheep, the trade of a villager, or a young one instead of a grown one.
 * The choice ends up in the entity data text of the NPC, next to anything the author wrote there.
 */
final class MobTraits {

    /** One choice. {@code name} is a text under {@code look.mob_trait}, the values are under {@code option.mob}. */
    record Trait(String name, List<String> values, Function<CompoundTag, String> read,
                 BiConsumer<CompoundTag, String> write) {}

    private static final List<String> DYES = List.of("white", "orange", "magenta", "light_blue", "yellow", "lime",
            "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black");
    private static final Set<String> GROWS_UP = Set.of("axolotl", "armadillo", "bee", "camel", "cat", "chicken",
            "cow", "donkey", "fox", "goat", "happy_ghast", "hoglin", "horse", "llama", "trader_llama", "mooshroom", "mule", "nautilus", "ocelot",
            "panda", "pig", "polar_bear", "rabbit", "sheep", "skeleton_horse", "zombie_horse", "sniffer", "strider",
            "turtle", "villager", "wolf");
    private static final Set<String> SMALL_MONSTERS = Set.of("zombie", "husk", "drowned", "zombie_villager",
            "zombified_piglin", "piglin", "zoglin");

    private MobTraits() {}

    static List<Trait> of(String mobId) {
        return switch (mobId) {
            case "minecraft:cat" -> List.of(named("breed", "variant", "minecraft:", "black", "tabby", "red", "siamese",
                    "british_shorthair", "calico", "persian", "ragdoll", "white", "jellie", "all_black"));
            case "minecraft:wolf" -> List.of(named("breed", "variant", "minecraft:", "pale", "spotted", "snowy",
                    "black", "ashen", "rusty", "woods", "chestnut", "striped"));
            case "minecraft:chicken", "minecraft:cow", "minecraft:frog", "minecraft:pig" -> List.of(named("breed", "variant", "minecraft:", "temperate", "warm", "cold"));
            case "minecraft:fox" -> List.of(named("breed", "Type", "", "red", "snow"));
            case "minecraft:mooshroom" -> List.of(named("breed", "Type", "", "red", "brown"));
            case "minecraft:panda" -> List.of(panda());
            case "minecraft:parrot" -> List.of(numbered("color", "Variant", 0, List.of("red", "blue", "green", "cyan",
                    "gray")));
            case "minecraft:axolotl" -> List.of(numbered("color", "Variant", 0, List.of("pink", "brown", "gold",
                    "cyan", "blue")));
            case "minecraft:llama", "minecraft:trader_llama" -> List.of(numbered("color", "Variant", 0,
                    List.of("creamy", "white", "brown", "gray")));
            case "minecraft:rabbit" -> List.of(numbered("color", "RabbitType", 0, List.of("brown", "white", "black",
                    "white_splotched", "gold", "salt")));
            case "minecraft:horse" -> List.of(
                    bits("color", 0, List.of("white", "creamy", "chestnut", "brown", "black", "gray", "dark_brown")),
                    bits("markings", 8, List.of("none", "white", "white_field", "white_dots", "black_dots")));
            case "minecraft:sheep" -> List.of(numbered("color", "Color", 0, DYES), flag("sheared", "Sheared"));
            // Without the number a shulker has its own purple.
            case "minecraft:shulker" -> List.of(numbered("color", "Color", 16,
                    IntStream.range(0, 17).mapToObj(i -> i == 16 ? "plain" : DYES.get(i)).toList()));
            case "minecraft:villager", "minecraft:zombie_villager" -> List.of(
                    villager("work", "profession", "none", "armorer", "butcher", "cartographer", "cleric", "farmer",
                            "fisherman", "fletcher", "leatherworker", "librarian", "mason", "nitwit", "shepherd",
                            "toolsmith", "weaponsmith"),
                    villager("home", "type", "plains", "desert", "jungle", "savanna", "snow", "swamp", "taiga"));
            case "minecraft:creeper" -> List.of(flag("charged", "powered"));
            case "minecraft:armor_stand" -> List.of(flag("arms", "ShowArms"), flag("no_plate", "NoBasePlate"));
            default -> List.of();
        };
    }

    /** Whether this mob of Minecraft has a young form that looks different. */
    static boolean canBeYoung(String mobId) {
        String name = name(mobId);
        return GROWS_UP.contains(name) || SMALL_MONSTERS.contains(name);
    }

    static boolean isYoung(String data) {
        CompoundTag tag = parse(data);
        return tag.getIntOr("Age", 0) < 0 || tag.getBooleanOr("IsBaby", false);
    }

    static String young(String mobId, String data, boolean young) {
        CompoundTag tag = parse(data);
        tag.remove("Age");
        tag.remove("IsBaby");
        if (young && SMALL_MONSTERS.contains(name(mobId))) tag.putBoolean("IsBaby", true);
        else if (young) tag.putInt("Age", -24000);
        return text(tag);
    }

    static String read(Trait trait, String data) {
        String value = trait.read().apply(parse(data));
        return trait.values().contains(value) ? value : trait.values().get(0);
    }

    static String write(Trait trait, String data, String value) {
        CompoundTag tag = parse(data);
        trait.write().accept(tag, value);
        return text(tag);
    }

    /** Whether the text is entity data, or empty. */
    static boolean isData(String text) {
        try {
            return text.isBlank() || TagParser.parseCompoundFully(text) != null;
        } catch (CommandSyntaxException e) {
            return false;
        }
    }

    // ---- how mobs keep it ----

    private static Trait named(String name, String key, String prefix, String... values) {
        return new Trait(name, List.of(values), tag -> tag.getStringOr(key, "").replace("minecraft:", ""),
                (tag, value) -> tag.putString(key, prefix + value));
    }

    private static Trait numbered(String name, String key, int unset, List<String> values) {
        return new Trait(name, unset == 0 ? values : first(values, unset),
                tag -> at(values, tag.contains(key) ? tag.getIntOr(key, 0) : unset),
                (tag, value) -> tag.putInt(key, values.indexOf(value)));
    }

    /** The horse keeps color and markings in one number. */
    private static Trait bits(String name, int shift, List<String> values) {
        return new Trait(name, values, tag -> at(values, tag.getIntOr("Variant", 0) >> shift & 0xFF),
                (tag, value) -> tag.putInt("Variant", tag.getIntOr("Variant", 0) & ~(0xFF << shift)
                        | values.indexOf(value) << shift));
    }

    /** Pandas show a rare gene only when both are the same. */
    private static Trait panda() {
        return new Trait("breed", List.of("normal", "lazy", "worried", "playful", "brown", "weak", "aggressive"),
                tag -> tag.getStringOr("MainGene", ""), (tag, value) -> {
                    tag.putString("MainGene", value);
                    tag.putString("HiddenGene", value);
                });
    }

    private static Trait villager(String name, String key, String... values) {
        return new Trait(name, List.of(values),
                tag -> tag.getCompoundOrEmpty("VillagerData").getStringOr(key, "").replace("minecraft:", ""), (tag, value) -> {
                    CompoundTag data = tag.getCompoundOrEmpty("VillagerData");
                    if (!data.contains("profession")) data.putString("profession", "minecraft:none");
                    if (!data.contains("type")) data.putString("type", "minecraft:plains");
                    if (!data.contains("level")) data.putInt("level", 1);
                    data.putString(key, "minecraft:" + value);
                    tag.put("VillagerData", data);
                });
    }

    private static Trait flag(String name, String key) {
        return new Trait(name, List.of("no", "yes"), tag -> tag.getBooleanOr(key, false) ? "yes" : "no",
                (tag, value) -> {
                    if (value.equals("yes")) tag.putBoolean(key, true);
                    else tag.remove(key);
                });
    }

    private static List<String> first(List<String> values, int index) {
        List<String> ordered = new java.util.ArrayList<>(values);
        ordered.add(0, ordered.remove(index));
        return List.copyOf(ordered);
    }

    private static String at(List<String> values, int index) {
        return index >= 0 && index < values.size() ? values.get(index) : "";
    }

    private static String name(String mobId) {
        return mobId.startsWith("minecraft:") ? mobId.substring("minecraft:".length()) : "";
    }

    private static CompoundTag parse(String data) {
        try {
            return data.isBlank() ? new CompoundTag() : TagParser.parseCompoundFully(data);
        } catch (CommandSyntaxException unreadable) {
            return new CompoundTag();
        }
    }

    private static String text(CompoundTag tag) { return tag.isEmpty() ? "" : tag.toString(); }
}
