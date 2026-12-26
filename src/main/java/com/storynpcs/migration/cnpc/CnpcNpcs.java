package com.storynpcs.migration.cnpc;

import com.storynpcs.domain.npc.NpcLimbScale;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Saved clones: looks, stats, behaviour, equipment, drops and the links to dialogs and factions. */
final class CnpcNpcs {

    private static final int MAX_CONVERSATIONS = 12;
    private static final int MAX_LINES = 16;
    private static final int MAX_LINE_LENGTH = 256;
    private static final int MAX_CONDITIONS = 8;

    /** What Minecraft, CustomNPCs and other mods keep about the living entity, not about the character. */
    private static final Set<String> NOT_THE_CHARACTER = Set.of(
            "AbsorptionAmount", "Air", "Age", "Bred", "Brain", "CanPickUpLoot", "DeathTime", "FallDistance",
            "FallFlying", "Fire", "ForgeCaps", "ForgeData", "NeoForgeData", "ForcedAge", "Health", "HurtByTimestamp",
            "HurtTime", "InLove", "Invulnerable", "KilledTime", "LeftHanded", "Motion", "NoGravity", "OnGround",
            "PersistenceRequired", "PortalCooldown", "Pos", "Rotation", "UUID", "Attributes", "attributes",
            "HandItems", "ArmorItems", "ArmorDropChances", "HandDropChances", "DropChances", "MovingPos", "ModRev",
            "TotalTicksAlive", "StartPosNew", "neoforge:attachments", "MarkovGender", "MarkovGeneratorId");

    /** Small settings without a counterpart; they only show up in the full report. */
    private static final Set<String> MINOR = Set.of("StandingState", "Orientation", "npcInteracting", "stopAndInteract",
            "MovingPause", "MountControl", "ActiveRange", "DirectLOS", "AttackInvisible", "CanSwim", "ReactsToFire",
            "DisablePitch", "OrderedLines", "HideBodyWhenKilled", "FireIndirect", "AimWhileShooting", "GroundSound",
            "pRender3D", "pSpin", "pStick", "pXlr8", "pGlows", "pImpact", "ScriptLanguage", "NpcsTimers");

    /** Settings of the place, or notes the mod makes for itself. */
    private static final Set<String> PASSING = Set.of("Orientation", "npcInteracting", "NpcsTimers");

    private static final String[] EFFECTS = {"", "speed", "slowness", "haste", "mining_fatigue", "strength",
            "instant_health", "instant_damage", "jump_boost", "nausea", "regeneration", "resistance",
            "fire_resistance", "water_breathing", "invisibility", "blindness", "night_vision", "hunger", "weakness",
            "poison", "wither", "health_boost", "absorption", "saturation", "glowing", "levitation", "luck", "unluck",
            "slow_falling", "conduit_power", "dolphins_grace", "bad_omen", "hero_of_the_village"};

    private final CnpcExport export;

    CnpcNpcs(CnpcExport export) {
        this.export = export;
    }

    List<CnpcTranslator.Output> translate() {
        List<CnpcTranslator.Output> out = new ArrayList<>();
        Map<String, String> known = new LinkedHashMap<>();
        export.npcs.forEach((id, document) -> known.putIfAbsent(new Npc(id, document).translate(out), id));
        for (CnpcExport.Document document : export.standing) standing(document, known, out);
        return out;
    }

    /**
     * An NPC in the world. Often it was placed from a clone and is still the same;
     * then it needs no definition of its own.
     *
     * @param known what the NPCs so far look like in YAML, without their ids, and those ids
     */
    private void standing(CnpcExport.Document document, Map<String, String> known,
                          List<CnpcTranslator.Output> out) {
        String name = document.tag().getStringOr("Name", "");
        for (String id : export.freeNpcIds(name)) {
            List<CnpcTranslator.Output> made = new ArrayList<>();
            String content = new Npc(id, document).translate(made);
            String same = known.get(content);
            if (same == null && !export.mayUse(id, made.getLast())) continue;
            if (same == null) {
                known.put(content, id);
                export.addNpc(id, document.tag());
                out.addAll(made);
            }
            export.placed.put(document.path(), same == null ? id : same);
            return;
        }
    }

    /** The entity without what changes while it stands there, so that equal characters are equal. */
    static CompoundTag character(CompoundTag entity) {
        CompoundTag character = entity.copy();
        for (String key : entity.keySet()) {
            if (NOT_THE_CHARACTER.contains(key) || PASSING.contains(key)) character.remove(key);
        }
        return character;
    }

    /** The registry id of an effect, "" for none, or null when StoryNPCs has no such effect. */
    static String effect(int number) {
        if (number == 0) return "";
        return number > 0 && number < EFFECTS.length ? "minecraft:" + EFFECTS[number] : null;
    }

    private final class Npc {
        private final String id;
        private final CnpcExport.Document document;
        private final CompoundTag tag;
        private final CnpcNotes notes = new CnpcNotes();
        private final Map<String, Object> doc = new LinkedHashMap<>();
        private final Map<Integer, CnpcItem> weapons;

        Npc(String id, CnpcExport.Document document) {
            this.id = id;
            this.document = document;
            this.tag = document.tag();
            this.weapons = CnpcNbt.items(tag, "Weapons", export.items);
        }

        /** Returns its content without the id, to compare it with other NPCs. */
        String translate(List<CnpcTranslator.Output> out) {
            doc.put("schemaVersion", 1);
            doc.put("id", id);
            doc.put("display", display());
            doc.put("stats", stats());
            doc.put("ai", behaviour());
            doc.put("inventory", inventory());
            faction();
            conversations(out);
            voice();
            seenWhen();
            new CnpcRoles(export, id, tag, notes, doc).translate(out);
            rest();
            String name = tag.getStringOr("Name", "").trim();
            out.add(new CnpcTranslator.Output("npc", document.path(), name.isEmpty() ? document.path() : name,
                    doc, notes.list()));
            // Its scenes have files of their own.
            return CnpcTranslator.yaml(doc).replace(id, "@") + CnpcScenes.of(tag);
        }

        // ---- looks ----

        private Map<String, Object> display() {
            Map<String, Object> display = new LinkedHashMap<>();
            String name = CnpcText.said(tag.getStringOr("Name", "")).trim();
            display.put("name", name.isEmpty() ? "NPC" : name);
            display.put("title", CnpcText.said(tag.getStringOr("Title", "")).trim());
            notes.kept("Name", "the name");
            skin(display);
            texture(display, "CloakTexture", "cloakTexture", "cape");
            texture(display, "GlowTexture", "glowTexture", "glowing layer");
            if (tag.contains("OverlayGlowing")) display.put("overlayGlowing", tag.getBooleanOr("OverlayGlowing", false));
            if (tag.contains("ShowLayers")) display.put("showLayers", tag.getBooleanOr("ShowLayers", false));
            display.put("visibility", bounded("NpcVisible", 0, 0, 2));
            display.put("modelSize", bounded("Size", 5, 1, 30));
            notes.kept("Size", "the size");
            display.put("showNameMode", bounded("ShowName", 0, 0, 2));
            display.put("tint", CnpcNbt.number(tag, "SkinColor", 0xFFFFFF) & 0xFFFFFF);
            display.put("livingAnimation", !tag.getBooleanOr("NoLivingAnimation", false));
            display.put("hitboxState", bounded("IsStatue", 0, 0, 2));
            display.put("bossBarMode", bounded("BossBar", 0, 0, 2));
            display.put("bossBarColor", List.of("PINK", "BLUE", "RED", "GREEN", "YELLOW", "PURPLE", "WHITE")
                    .get(bounded("BossColor", 0, 0, 6)));
            model(display);
            return display;
        }

        private void skin(Map<String, Object> display) {
            String texture = tag.getStringOr("Texture", "").trim();
            if (CnpcText.isId(texture)) {
                display.put("skinTexture", texture);
                notes.kept("Texture", "the skin");
            }
            switch (tag.getIntOr("UsingSkinUrl", 0)) {
                case 1 -> {
                    CompoundTag profile = tag.getCompoundOrEmpty("SkinUsername");
                    String player = profile.isEmpty() ? tag.getStringOr("SkinUsername", "")
                            : profile.contains("name") ? profile.getStringOr("name", "") : profile.getStringOr("Name", "");
                    if (!player.isBlank()) {
                        display.put("skinSource", "PLAYER");
                        display.put("skinPlayer", player.trim());
                        notes.kept("SkinUsername", "the skin of a player");
                        return;
                    }
                }
                case 2 -> {
                    String url = tag.getStringOr("SkinUrl", "").trim();
                    if (!url.isEmpty() && url.length() <= 512) {
                        display.put("skinSource", "URL");
                        display.put("skinUrl", url);
                        notes.kept("SkinUrl", "the skin from the web");
                        return;
                    }
                }
                default -> { }
            }
            if (texture.startsWith("customnpcs:")) {
                notes.lost("Texture", "the skin is part of CustomNPCs: the default skin shows until you pick "
                        + "another or add its pictures as a resource pack");
            }
        }

        private void texture(Map<String, Object> display, String key, String field, String what) {
            String texture = tag.getStringOr(key, "").trim();
            if (texture.isEmpty()) return;
            if (!CnpcText.isId(texture)) {
                notes.lost(key, "its " + what + ", which has no valid file name");
                return;
            }
            display.put(field, texture);
            notes.kept(key, "the " + what);
            if (texture.startsWith("customnpcs:")) {
                notes.lost(key, "its " + what + " is part of CustomNPCs and needs its pictures as a resource pack");
            }
        }

        private void model(Map<String, Object> display) {
            CompoundTag model = tag.getCompoundOrEmpty("NpcModelData");
            String entity = model.getStringOr("EntityName", "").trim();
            String kind = entity.isEmpty() ? tag.getStringOr("id", "") : entity;
            String variant = switch (kind) {
                case "", "customnpcs:customnpc" -> "humanoid";
                case "customnpcs:customnpcalex" -> "alex";
                case "customnpcs:customnpcclassic" -> "classic_64x32";
                case "customnpcs:npcslime" -> "slime";
                case "customnpcs:npcgolem" -> "golem";
                case "customnpcs:npcdragon" -> "dragon";
                case "customnpcs:npccrystal" -> "crystal";
                case "customnpcs:npcpony" -> "pony";
                default -> null;
            };
            if (variant == null && !entity.isEmpty() && CnpcText.isId(entity) && !entity.startsWith("customnpcs:")) {
                mob(display, model, entity);
            } else if (variant == null) {
                notes.lost("NpcModelData", "its body: it looked like " + kind + " and now looks like a human");
            } else if (!variant.equals("humanoid")) {
                display.put("variant", variant);
                notes.kept("NpcModelData", "the body");
            }
            proportions(display, model);
            if (!CnpcNbt.compounds(model, "NewParts").isEmpty() || !CnpcNbt.compounds(model, "Parts").isEmpty()) {
                notes.lost("NpcModelData", "extra body parts such as horns, ears, tail or hair");
            }
        }

        private void mob(Map<String, Object> display, CompoundTag model, String entity) {
            display.put("modelId", entity);
            notes.kept("NpcModelData", "the body of " + entity);
            String data = model.getCompoundOrEmpty("ExtraData").toString();
            if (!model.getCompoundOrEmpty("ExtraData").isEmpty() && data.length() <= 2048) display.put("mobData", data);
            String texture = tag.getStringOr("Texture", "").trim();
            if (CnpcText.isId(texture) && !texture.startsWith("customnpcs:")) display.put("mobTexture", texture);
        }

        /** Where the parts sit is worked out again from their sizes, as the editor of CustomNPCs does too. */
        private void proportions(Map<String, Object> display, CompoundTag model) {
            Map<String, Object> sizes = new LinkedHashMap<>();
            Map.of("head", "HeadConfig", "body", "BodyConfig", "arms", "ArmsConfig", "legs", "LegsConfig")
                    .forEach((limb, key) -> {
                        List<Float> sides = sides(model, key);
                        if (!isNormal(sides)) sizes.put(limb, sides);
                    });
            if (!sizes.isEmpty()) {
                display.put("bodyScale", sizes);
                notes.kept("NpcModelData", "the proportions of its head, body, arms and legs");
            }
            if (differs(model, "ArmsConfig", "Arms2Config") || differs(model, "LegsConfig", "Legs2Config")) {
                notes.lost("NpcModelData", "different sizes for the left and the right arm or leg");
            }
        }

        private static boolean differs(CompoundTag model, String left, String right) {
            return model.contains(right) && !sides(model, left).equals(sides(model, right));
        }

        private static boolean isNormal(List<Float> sides) {
            return sides.stream().allMatch(side -> Math.abs(side - 1) <= 0.01f);
        }

        private static List<Float> sides(CompoundTag model, String key) {
            CompoundTag limb = model.getCompoundOrEmpty(key);
            return java.util.stream.Stream.of("ScaleX", "ScaleY", "ScaleZ").map(side -> limb.contains(side)
                    ? Math.clamp(limb.getFloatOr(side, 0.0F), NpcLimbScale.MIN, NpcLimbScale.MAX) : 1.0f).toList();
        }

        // ---- stats ----

        private Map<String, Object> stats() {
            Map<String, Object> stats = new LinkedHashMap<>();
            stats.put("maxHealth", number("MaxHealth", 20, 0.5, 100_000));
            stats.put("attackDamage", number("AttackStrenght", 5, 0, 10_000));
            // The number 5 is the walking speed 0.25 in both mods.
            stats.put("movementSpeed", number("MoveSpeed", 5, 0, 100) / 20.0);
            stats.put("healthRegenPerSecond", number("HealthRegen", 1, 0, 1_000));
            stats.put("combatRegenPerSecond", number("CombatRegen", 0, 0, 1_000));
            stats.put("respawnTimeSeconds", bounded("RespawnTime", 20, 0, 86_400));
            stats.put("aggroRange", bounded("AggroRange", 16, 0, 128));
            notes.kept("MaxHealth", "the fighting values");
            int cycle = tag.getIntOr("SpawnCycle", 0);
            stats.put("defeat", Map.of("mode", cycle >= 3 ? "DIE" : "HIDE"));
            if (cycle == 1 || cycle == 2) {
                notes.lost("SpawnCycle", "\"respawns only by " + (cycle == 1 ? "day" : "night") + "\": it now comes "
                        + "back at any time");
            }

            Map<String, Object> melee = new LinkedHashMap<>();
            melee.put("attackDelayTicks", bounded("AttackSpeed", 20, 1, 1_200));
            melee.put("attackRange", number("AttackRange", 2, 0.5, 64));
            melee.put("knockbackStrength", number("KnockBack", 0, 0, 10));
            effect(melee, "PotionEffect", "PotionDuration", "PotionAmp", "its hits");
            stats.put("melee", melee);
            stats.put("ranged", ranged());

            CompoundTag resists = tag.getCompoundOrEmpty("Resistances");
            Map<String, Object> resistances = new LinkedHashMap<>();
            for (String key : List.of("Knockback", "Arrow", "Melee", "Explosion")) {
                double value = CnpcNbt.hasNumber(resists, key) ? resists.getDoubleOr(key, 0) : 1;
                resistances.put(key.toLowerCase(java.util.Locale.ROOT), Math.max(0, Math.min(2, value)));
            }
            stats.put("resistances", resistances);
            Map<String, Object> immunities = new LinkedHashMap<>();
            immunities.put("potion", tag.getBooleanOr("PotionImmune", false));
            immunities.put("fall", tag.getBooleanOr("NoFallDamage", false));
            immunities.put("sunlight", !tag.getBooleanOr("BurnInSun", false));
            immunities.put("fire", tag.getBooleanOr("ImmuneToFire", false));
            immunities.put("drowning", tag.contains("CanDrown") && !tag.getBooleanOr("CanDrown", false));
            immunities.put("cobweb", tag.getBooleanOr("IgnoreCobweb", false));
            stats.put("immunities", immunities);
            stats.put("creatureType", creatureType());
            return stats;
        }

        private String creatureType() {
            if (tag.get("CreatureType") instanceof net.minecraft.nbt.StringTag) {
                String type = tag.getStringOr("CreatureType", "");
                return type.contains("undead") ? "UNDEAD" : type.contains("arthropod") ? "ARTHROPOD"
                        : type.contains("illager") ? "ILLAGER" : type.contains("aquatic") ? "AQUATIC" : "NORMAL";
            }
            return List.of("NORMAL", "UNDEAD", "ARTHROPOD", "ILLAGER", "AQUATIC")
                    .get(bounded("CreatureType", 0, 0, 4));
        }

        private Map<String, Object> ranged() {
            Map<String, Object> ranged = new LinkedHashMap<>();
            boolean shoots = weapons.containsKey(1); // CustomNPCs shoots when there is something to shoot
            ranged.put("enabled", shoots);
            ranged.put("damage", number("pDamage", 4, 0, 10_000));
            ranged.put("projectileSpeed", number("pSpeed", 10, 1, 100) / 10.0);
            ranged.put("projectileSize", number("pSize", 5, 0.1, 80) / 10.0);
            ranged.put("areaDamage", number("pArea", 0, 0, 64));
            ranged.put("trail", tag.getIntOr("pTrail", 0) != 0);
            ranged.put("delayTicks", 1);
            ranged.put("range", number("MaxFiringRange", 15, 0.5, 128));
            ranged.put("fireRateTicks", Math.max(1, Math.min(600,
                    (CnpcNbt.number(tag, "minDelay", 20) + CnpcNbt.number(tag, "maxDelay", 40)) / 2)));
            ranged.put("shotCount", bounded("ShotCount", 1, 1, 16));
            ranged.put("accuracyPercent", bounded("Accuracy", 60, 0, 100));
            ranged.put("gravityAffected", !tag.contains("pPhysics") || tag.getBooleanOr("pPhysics", false));
            if (!shoots) return ranged;
            effect(ranged, "pEffect", "pDur", "pEffAmp", "its shots");
            String hit = tag.getStringOr("HitSound", "").trim();
            if (CnpcText.isId(hit)) ranged.put("impactSoundId", hit);
            if (tag.getIntOr("BurstCount", 0) > 1) {
                notes.lost("BurstCount", "shooting in bursts of " + tag.getIntOr("BurstCount", 0));
            }
            if (tag.getIntOr("DistanceToMelee", 0) > 0) {
                notes.lost("DistanceToMelee", "\"fights hand to hand within " + tag.getIntOr("DistanceToMelee", 0)
                        + " blocks\"");
            }
            String shot = tag.getStringOr("FiringSound", "");
            if (!shot.isBlank() && !shot.equals("minecraft:entity.arrow.shoot")) {
                notes.lost("FiringSound", "the sound of its shots, " + shot);
            }
            notes.kept("pDamage", "the ranged attack");
            return ranged;
        }

        private void effect(Map<String, Object> attack, String type, String seconds, String strength, String what) {
            int number = tag.getIntOr(type, 0);
            String effect = CnpcNpcs.effect(number);
            if (effect == null) {
                notes.lost(type, number == 666 ? what + " setting players on fire"
                        : "an unknown effect (" + number + ") of " + what);
            } else if (!effect.isEmpty()) {
                attack.put("effectId", effect);
                attack.put("effectDurationTicks", Math.max(0, Math.min(6_000, CnpcNbt.number(tag, seconds, 5) * 20)));
                attack.put("effectAmplifier", bounded(strength, 0, 0, 4));
            }
        }

        // ---- behaviour ----

        private Map<String, Object> behaviour() {
            Map<String, Object> ai = new LinkedHashMap<>();
            int moving = tag.getIntOr("MovingState", 0);
            List<Map<String, Object>> path = new ArrayList<>();
            for (CompoundTag point : CnpcNbt.compounds(tag, "MovingPathNew")) {
                int[] at = point.getIntArray("Array").orElse(new int[0]);
                if (at.length == 3) path.add(Map.of("x", at[0] + 0.5, "y", (double) at[1], "z", at[2] + 0.5));
            }
            boolean patrols = moving == 2 && path.size() > 1;
            ai.put("movementType", moving == 1 ? "WANDERING" : patrols ? "PATHING" : "STANDING");
            if (patrols) {
                ai.put("waypointPath", Map.of("mode", tag.getIntOr("MovingPatern", 0) == 1 ? "PING_PONG" : "LOOP",
                        "waypoints", path));
                notes.kept("MovingPathNew", "the patrol path, at the same coordinates");
            }
            ai.put("walkingRange", bounded("WalkingRange", 10, 0, 128));
            int doors = CnpcNbt.number(tag, "DoorInteract", 2);
            ai.put("doorInteract", doors != 2);
            ai.put("doorBust", doors == 0);
            ai.put("avoidWater", !tag.contains("AvoidsWater") || tag.getBooleanOr("AvoidsWater", false));
            ai.put("returnToStart", !tag.contains("ReturnToStart") || tag.getBooleanOr("ReturnToStart", false));
            ai.put("leapAtTarget", tag.getBooleanOr("CanLeap", false));
            ai.put("sprintToTarget", tag.getBooleanOr("CanSprint", false));
            int shelter = CnpcNbt.number(tag, "FindShelter", 2);
            ai.put("shelterIndoors", shelter == 0);
            ai.put("seekShade", shelter == 1 || tag.getBooleanOr("AvoidsSun", false));
            int attacked = tag.getIntOr("OnAttack", 0);
            ai.put("tacticalStance", attacked == 3 ? "PASSIVE" : "GUARD");
            ai.put("strikeTolerance", 0);
            ai.put("panicOnHurt", attacked == 1);
            ai.put("avoidTargets", attacked == 2);
            ai.put("attackOnSight", attacked == 0);
            ai.put("defendAllies", tag.getBooleanOr("DefendFaction", false));
            int pose = tag.getIntOr("MoveState", 0);
            ai.put("animationStance", switch (pose) {
                case 1 -> "SITTING";
                case 2 -> "LYING";
                case 4 -> "SNEAKING";
                case 5 -> "DANCING";
                case 6 -> "AIMING";
                default -> "NORMAL";
            });
            if (pose == 3 || pose == 7) {
                notes.lost("MoveState", "its pose, " + (pose == 3 ? "hugging" : "crawling"));
            }
            int movement = tag.getIntOr("MovementType", 0);
            if (movement == 1 || movement == 2) {
                notes.lost("MovementType", "it " + (movement == 1 ? "flies" : "swims") + ": StoryNPCs walk");
            }
            for (String axis : List.of("X", "Y", "Z")) {
                float offset = tag.contains("PositionOffset" + axis) ? tag.getFloatOr("PositionOffset" + axis, 0) : 5;
                if (Math.abs(offset - 5) > 0.01f && offset != 0) {
                    notes.lost("PositionOffset" + axis, "the shifted position of its model");
                    break;
                }
            }
            notes.kept("OnAttack", "the behaviour");
            return ai;
        }

        // ---- things ----

        private Map<String, Object> inventory() {
            Map<String, Object> inventory = new LinkedHashMap<>();
            Map<String, Object> equipment = new LinkedHashMap<>();
            List<String> armor = List.of("HELMET", "CHESTPLATE", "LEGGINGS", "BOOTS");
            CnpcNbt.items(tag, "Armor", export.items).forEach((slot, item) -> {
                if (slot < armor.size()) equip(equipment, armor.get(slot), item);
            });
            Map<Integer, String> hands = Map.of(0, "RIGHT_HAND", 1, "PROJECTILE", 2, "LEFT_HAND");
            weapons.forEach((slot, item) -> {
                if (hands.containsKey(slot)) equip(equipment, hands.get(slot), item);
            });
            inventory.put("equipment", equipment);
            if (!equipment.isEmpty()) notes.kept("Weapons", "what it wears and holds");

            Map<Integer, Float> chances = CnpcNbt.bySlot(tag.getListOrEmpty("DropChance"),
                    (entry, k) -> entry.getFloatOr(k, 0), "Integer");
            Map<Integer, CnpcItem> loot = CnpcNbt.items(tag, "NpcInv", export.items);
            List<Map<String, Object>> drops = new ArrayList<>();
            loot.forEach((slot, item) -> {
                Map<String, Object> stack = stack(item, "NpcInv", "the drop ");
                if (stack == null) return;
                float chance = chances.getOrDefault(slot, 100f);
                int percent = Math.max(0, Math.min(100, Math.round(chance)));
                if (chance > 0 && percent == 0) percent = 1;
                if (Math.abs(percent - chance) > 0.001f) {
                    notes.lost("DropChance", "the exact drop chance of " + item.id() + ": " + chance + "% became "
                            + percent + "%");
                }
                drops.add(Map.of("item", stack, "chancePercent", percent));
            });
            inventory.put("drops", drops.size() > 21 ? drops.subList(0, 21) : drops);
            if (!drops.isEmpty()) notes.kept("NpcInv", "the drops");
            inventory.put("lootMode", tag.getIntOr("LootMode", 0) == 1 ? "AUTO_PICKUP" : "NORMAL");
            int least = Math.max(0, tag.getIntOr("MinExp", 0));
            inventory.put("minExp", least);
            inventory.put("maxExp", Math.max(least, tag.getIntOr("MaxExp", 0)));
            return inventory;
        }

        private void equip(Map<String, Object> equipment, String slot, CnpcItem item) {
            Map<String, Object> stack = stack(item, "Weapons", "");
            if (stack != null) equipment.put(slot, stack);
        }

        private Map<String, Object> stack(CnpcItem item, String key, String what) {
            if (!item.known()) {
                notes.lost(key, what + item.id() + ", which no installed mod has");
                return null;
            }
            Map<String, Object> stack = new LinkedHashMap<>();
            stack.put("itemId", item.id());
            stack.put("count", Math.min(item.count(), 99));
            if (item.data().length() > 4096) {
                notes.lost(key, what + item.id() + " lost its name, enchantments and text, because they are too long");
            } else if (!item.data().isEmpty()) {
                stack.put("components", item.data());
            }
            return stack;
        }

        // ---- links ----

        private void faction() {
            int faction = CnpcNbt.number(tag, "FactionID", -1);
            if (faction < 0) return;
            if (export.hasFaction(faction)) {
                doc.put("factionId", CnpcText.factionId(faction));
                notes.kept("FactionID", "the faction");
            } else {
                notes.lost("FactionID", "its faction " + faction + ", which was not found");
            }
            CnpcConditions.factionPoints(tag.getCompoundOrEmpty("FactionPoints"), export, new CnpcNotes(), (id, points) ->
                    notes.lost("FactionPoints", "the " + Math.abs(points) + " faction points for defeating it"));
        }

        private void conversations(List<CnpcTranslator.Output> out) {
            List<String> open = new ArrayList<>();
            for (int dialog : CnpcDialogs.slots(tag).values()) {
                if (export.hasDialog(dialog)) {
                    String conversation = CnpcText.dialogId(dialog);
                    if (!open.contains(conversation)) open.add(conversation);
                } else {
                    notes.lost("NPCDialogOptions", "its dialog " + dialog + ", which was not found: copy the "
                            + "\"dialogs\" folder too");
                }
            }
            String own = CnpcRoles.talk(export, id, tag, notes, out);
            if (own != null) open.add(own);
            if (open.isEmpty()) return;
            doc.put("dialogueId", open.getFirst());
            if (open.size() > 1) {
                doc.put("moreDialogues", open.subList(1, Math.min(open.size(), MAX_CONVERSATIONS + 1)));
            }
            notes.kept("NPCDialogOptions", open.size() == 1 ? "the conversation"
                    : open.size() + " conversations, tried in the same order");
        }

        private void voice() {
            Map<String, Object> voice = new LinkedHashMap<>();
            Map<String, Object> lines = new LinkedHashMap<>();
            says(lines, "NpcInteractLines", "interact");
            says(lines, "NpcLines", "idle");
            says(lines, "NpcAttackLines", "attack");
            says(lines, "NpcKillLines", "kill");
            says(lines, "NpcKilledLines", "death");
            if (!lines.isEmpty()) {
                voice.put("lines", lines);
                notes.kept("NpcLines", "what it says");
            }
            if (!CnpcNbt.lines(tag, "NpcInteractNPCLines").isEmpty()) {
                notes.lost("NpcInteractNPCLines", "what it says to other NPCs");
            }
            Map<String, Object> sounds = new LinkedHashMap<>();
            sound(sounds, "NpcIdleSound", "idle");
            sound(sounds, "NpcAngrySound", "attack");
            sound(sounds, "NpcHurtSound", "hurt");
            sound(sounds, "NpcDeathSound", "death");
            sound(sounds, "NpcStepSound", "step");
            if (!sounds.isEmpty()) voice.put("sounds", sounds);
            if (!voice.isEmpty()) doc.put("voice", voice);
        }

        private void says(Map<String, Object> lines, String key, String moment) {
            List<String> said = new ArrayList<>();
            boolean songs = false;
            for (CompoundTag line : CnpcNbt.lines(tag, key)) {
                String text = CnpcText.said(line.getStringOr("Line", "")).trim();
                songs |= !line.getStringOr("Song", "").isBlank();
                if (text.isEmpty()) continue;
                if (text.length() > MAX_LINE_LENGTH) {
                    notes.lost(key, "the end of a very long line: \"" + text.substring(0, 40) + "...\"");
                    text = text.substring(0, MAX_LINE_LENGTH).trim();
                }
                said.add(text);
            }
            if (songs) notes.lost(key, "the sounds that play with its lines");
            if (said.size() > MAX_LINES) {
                notes.lost(key, (said.size() - MAX_LINES) + " of its " + said.size() + " lines: StoryNPCs keeps "
                        + MAX_LINES + " for each moment");
            }
            if (!said.isEmpty()) lines.put(moment, said.subList(0, Math.min(said.size(), MAX_LINES)));
        }

        private void sound(Map<String, Object> sounds, String key, String cue) {
            String sound = tag.getStringOr(key, "").trim();
            // The sound every NPC makes anyway.
            if (!CnpcText.isId(sound) || sound.equals("minecraft:entity.player.hurt")) return;
            sounds.put(cue, sound);
            CnpcDialogs.customSound(sound, key, notes);
        }

        private void seenWhen() {
            var conditions = CnpcConditions.read(tag.getCompoundOrEmpty("VisibleAvailability"), export, notes);
            if (conditions.isEmpty()) return;
            if (conditions.size() > MAX_CONDITIONS) {
                notes.lost("VisibleAvailability", (conditions.size() - MAX_CONDITIONS) + " of the "
                        + conditions.size() + " conditions for seeing it");
                conditions = conditions.subList(0, MAX_CONDITIONS);
            }
            doc.put("availability", Map.of("otherwise", "HIDE", "conditions", conditions));
            notes.kept("VisibleAvailability", "who can see it");
        }

        // ---- everything else ----

        private void rest() {
            List<String> scripts = export.scripts.of(tag, notes);
            if (!scripts.isEmpty()) doc.put("scripts", scripts);
            if (!tag.getStringOr("LinkedNpcName", "").isBlank()) {
                notes.lost("LinkedNpcName", "the link to the NPC \"" + tag.getStringOr("LinkedNpcName", "") + "\"");
            }
            boolean transforms = tag.keySet().stream().anyMatch(key ->
                    key.startsWith("TransformHas") && tag.getBooleanOr(key, false));
            if (transforms) notes.lost("TransformIsActive", "its second look or behaviour for the night");
            for (String key : tag.keySet().stream().sorted().toList()) {
                if (NOT_THE_CHARACTER.contains(key) || key.contains(":")) {
                    notes.ignored(key, "only about the living entity");
                } else if (MINOR.contains(key)) {
                    notes.ignored(key, "small settings without a counterpart");
                }
            }
        }

        private int bounded(String key, int absent, int min, int max) {
            return (int) number(key, absent, min, max);
        }

        private double number(String key, double absent, double min, double max) {
            double value = CnpcNbt.hasNumber(tag, key) ? tag.getDoubleOr(key, 0) : absent;
            double allowed = Math.max(min, Math.min(max, value));
            if (allowed != value) {
                notes.lost(key, key + " " + value + ": the " + (value < min ? "least" : "most") + " here is " + allowed);
            }
            return allowed;
        }
    }
}
