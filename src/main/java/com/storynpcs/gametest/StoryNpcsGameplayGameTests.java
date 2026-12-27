package com.storynpcs.gametest;

import com.storynpcs.command.OpLevel;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.companion.CompanionProfile;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.npc.NpcAvailability;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcVoice;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.role.follower.FollowerRole;
import com.storynpcs.domain.role.transporter.TransporterRole;
import com.storynpcs.domain.transport.TransportLocation;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.network.StoryNpcsNetwork;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.item.StoryNpcsItems;
import com.storynpcs.service.FollowerStateMutationRequest;
import com.storynpcs.service.PlayerProgressionActionRequest;
import com.storynpcs.service.QuestProgressionMutationRequest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * What a player actually experiences: NPCs that stay and come back, companions
 * that work for you, transporters that take you places, and quests that notice
 * what you do. Each test uses a real server player in the live world.
 */
public final class StoryNpcsGameplayGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";

    private StoryNpcsGameplayGameTests() {}

    // ---- talking and being there ----

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void clickedNpcSaysItsLine(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "talker", def -> {
            var voice = new NpcVoice();
            voice.setLinesFor(NpcVoice.Moment.INTERACT, List.of("Hello @player, I am @npc"));
            voice.setLinesFor(NpcVoice.Moment.ATTACK, List.of("Stop!"));
            voice.setLinesFor(NpcVoice.Moment.DEATH, List.of("Farewell"));
            def.setVoice(voice);
        });
        withPlayer(helper, player -> {
            npc.interact(player, InteractionHand.MAIN_HAND, npc.position());
            helper.assertTrue(heard(player, npc).equals(
                            List.of("Hello " + player.getName().getString() + ", I am talker")),
                    "a click makes it talk, heard " + heard(player, npc));
            var husk = helper.spawn(EntityType.HUSK, new BlockPos(2, 1, 1));
            npc.getThreatManager().addThreat(husk.getUUID(), 100);
            helper.succeedWhen(() -> {
                helper.assertTrue(heard(player, npc).contains("Stop!"), "it calls out when a fight starts");
                if (npc.isAlive()) npc.hurt(npc.damageSources().genericKill(), Float.MAX_VALUE);
                helper.assertTrue(heard(player, npc).contains("Farewell"), "it has last words");
                husk.discard();
                leave(player);
            });
        });
    }

    /** A chunk that is left while an arrow of an NPC still sticks in it is saved with the arrow. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void whatAnNpcShootsCanBeSaved(GameTestHelper helper) {
        var arrow = helper.spawn(StoryNpcRegistry.NPC_PROJECTILE.get(), new BlockPos(1, 1, 1));
        var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, arrow.registryAccess());
        helper.assertTrue(arrow.save(saved), "it is part of the world");
        helper.assertTrue(arrow.pickup == net.minecraft.world.entity.projectile.arrow.AbstractArrow.Pickup.DISALLOWED,
                "and nobody can pick it up");
        var again = EntityType.create(TagValueInput.create(ProblemReporter.DISCARDING, arrow.registryAccess(),
                saved.buildResult()), helper.getLevel(), EntitySpawnReason.LOAD).orElseThrow();
        helper.assertTrue(again instanceof com.storynpcs.entity.NpcProjectileEntity, "it comes back as what it was");
        arrow.discard();
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void hiddenNpcAppearsOnceThePlayerQualifies(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "hermit", def -> {
            var availability = new NpcAvailability();
            availability.setConditions(List.of(
                    new DialogueCondition(DialogueCondition.Type.PLAYER_LEVEL, "LEVEL", ">=", "5")));
            def.setAvailability(availability);
        });
        withPlayer(helper, player -> {
            helper.assertFalse(npc.broadcastToPlayer(player), "the client never learns about a hidden NPC");
            helper.assertTrue(!npc.interact(player, InteractionHand.MAIN_HAND, npc.position()).consumesAction(),
                    "a hidden NPC cannot be used");
            player.setExperienceLevels(5);
            helper.succeedWhen(() -> {
                helper.assertTrue(npc.broadcastToPlayer(player), "it appears within a second of reaching level 5");
                leave(player);
            });
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void turnedAwayPlayerGetsTheRefusalOnly(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "snob", def -> {
            var availability = new NpcAvailability();
            availability.setOtherwise(NpcAvailability.Otherwise.REFUSE);
            availability.setRefusal("Come back later, @player.");
            availability.setConditions(List.of(
                    new DialogueCondition(DialogueCondition.Type.PLAYER_LEVEL, "LEVEL", ">=", "5")));
            def.setAvailability(availability);
            def.setCompanion(new CompanionProfile());
        });
        withPlayer(helper, player -> {
            helper.assertFalse(npc.isHiddenFrom(player), "it is still there to see");
            npc.interact(player, InteractionHand.MAIN_HAND, npc.position());
            helper.assertTrue(heard(player, npc).equals(
                            List.of("Come back later, " + player.getName().getString() + ".")),
                    "it turns the player away, heard " + heard(player, npc));
            helper.assertTrue(npc.getFollowerRole() == null || npc.getFollowerRole().getOwnerUuid() == null,
                    "and offers nothing");
            leave(player);
            helper.succeed();
        });
    }

    // ---- size ----

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "size")
    public static void hitboxFollowsTheAuthoredSize(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "sized", def -> def.getDisplay().setModelSize(30));
        assertHitbox(helper, npc, 3.6F, 11.8F);
        helper.runAfterDelay(5, () -> {
            assertHitbox(helper, npc, 3.6F, 11.8F);
            resize(npc, "sized", 1);
            helper.succeedWhen(() -> assertHitbox(helper, npc, 0.12F, 0.36F));
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "size")
    public static void npcHasTheSizeOfTheMobItLooksLike(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "chicken", def -> def.getDisplay().becomeMob("minecraft:chicken"));
        StoryNpcEntity big = npc(helper, "big_chicken", def -> {
            def.getDisplay().becomeMob("minecraft:chicken");
            def.getDisplay().setModelSize(10);
        });
        StoryNpcEntity human = npc(helper, "human", def -> {});
        StoryNpcEntity missing = npc(helper, "missing", def -> def.getDisplay().becomeMob("not_installed:beast"));
        helper.succeedWhen(() -> {
            assertHitbox(helper, npc, 0.4F, 0.7F);
            assertHitbox(helper, big, 0.8F, 1.4F);
            // A mob of a mod that is gone: a human stands in for it.
            assertHitbox(helper, missing, human.getBbWidth(), human.getBbHeight());
            helper.assertTrue(human.getVehicleAttachmentPoint(human).y > 0.6, "a human sits down on a chair or boat");
            helper.assertTrue(npc.getVehicleAttachmentPoint(npc).y == 0, "a chicken stands on it");
        });
    }

    /** Authors wrote these on Minecraft 1.21.1, or write them now; both have to give the same look. */
    @GameTest(template = TEMPLATE, batch = "size")
    public static void mobDataOfOlderMinecraftStillCounts(GameTestHelper helper) {
        String saddle = "{id:\"minecraft:saddle\",count:1}";
        String helmet = "{id:\"minecraft:diamond_helmet\",count:1}";
        assertMobData(helper, "horse", "{Variant:259,Tame:1b,SaddleItem:" + saddle + "}",
                "{Variant:259,equipment:{saddle:" + saddle + "}}");
        assertMobData(helper, "horse", "{equipment:{saddle:" + saddle + "}}", "{equipment:{saddle:" + saddle + "}}");
        assertMobData(helper, "zombie", "{ArmorItems:[{},{},{}," + helmet + "],IsBaby:1b}",
                "{IsBaby:1b,equipment:{head:" + helmet + "}}");
        assertMobData(helper, "zombie", "{equipment:{head:" + helmet + "}}", "{equipment:{head:" + helmet + "}}");
        assertMobData(helper, "sheep", "{CustomName:'\"jeb_\"'}", "{CustomName:\"jeb_\"}");
        assertMobData(helper, "sheep", "{CustomName:\"jeb_\"}", "{CustomName:\"jeb_\"}");
        String villager = "{VillagerData:{profession:\"minecraft:cleric\",type:\"minecraft:desert\",level:1}}";
        for (String[] same : new String[][] {{"villager", villager}, {"zombie_villager", villager},
                {"cat", "{variant:\"minecraft:siamese\"}"}, {"wolf", "{variant:\"minecraft:ashen\"}"},
                {"frog", "{variant:\"minecraft:cold\"}"}, {"pig", "{variant:\"minecraft:cold\"}"},
                {"cow", "{variant:\"minecraft:warm\"}"}, {"chicken", "{variant:\"minecraft:warm\"}"},
                {"fox", "{Type:\"snow\"}"}, {"mooshroom", "{Type:\"brown\"}"},
                {"panda", "{MainGene:\"lazy\",HiddenGene:\"lazy\"}"}, {"parrot", "{Variant:3}"},
                {"axolotl", "{Variant:4}"}, {"llama", "{Variant:2}"}, {"rabbit", "{RabbitType:4}"},
                {"sheep", "{Color:14b,Sheared:1b}"}, {"shulker", "{Color:5b}"}, {"creeper", "{powered:1b}"},
                {"armor_stand", "{ShowArms:1b,NoBasePlate:1b}"}, {"cow", "{Age:-24000}"}}) {
            assertMobData(helper, same[0], same[1], same[1]);
        }
        helper.succeed();
    }

    private static void assertMobData(GameTestHelper helper, String mob, String written, String kept) {
        var display = new com.storynpcs.domain.npc.NpcDisplay();
        display.becomeMob("minecraft:" + mob);
        display.setMobData(written);
        var look = com.storynpcs.domain.npc.DisplayProjectionResolver.resolve(display);
        var figure = com.storynpcs.entity.MobBody.create(look, helper.getLevel()).orElseThrow().figure();
        var saved = TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, figure.registryAccess());
        figure.saveWithoutId(saved);
        var has = saved.buildResult();
        try {
            helper.assertTrue(net.minecraft.nbt.NbtUtils.compareNbt(net.minecraft.nbt.TagParser.parseCompoundFully(kept), has, false),
                    mob + " " + written + " became " + has);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException typo) {
            throw new IllegalArgumentException(kept, typo);
        }
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "size")
    public static void giantStillWalksUnderALowCeiling(GameTestHelper helper) {
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                helper.setBlock(new BlockPos(x, 0, z), net.minecraft.world.level.block.Blocks.STONE);
                helper.setBlock(new BlockPos(x, 3, z), net.minecraft.world.level.block.Blocks.STONE);
            }
        }
        StoryNpcEntity npc = npc(helper, "indoors", def -> {
            def.getDisplay().setModelSize(30);
            def.getAi().setTacticalStance(com.storynpcs.domain.npc.TacticalStance.AGGRESSIVE);
        });
        var start = helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 1, 0.5));
        var goal = helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 1, 2.5));
        npc.snapTo(start.x, start.y, start.z);
        float health = npc.getHealth();
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(npc.position().distanceTo(start) < 0.1, "it stays where it was put");
            npc.getNavigation().moveTo(goal.x, goal.y, goal.z, 1.0);
            helper.succeedWhen(() -> {
                helper.assertTrue(npc.position().distanceTo(goal) < 1.0, "it walks across the room");
                helper.assertTrue(npc.getHealth() == health, "the ceiling does not hurt it");
            });
        });
    }

    private static void resize(StoryNpcEntity npc, String name, int size) {
        var service = StoryNpcsAccess.mod(npc).getApplicationService();
        NamespacedId id = NamespacedId.of("storynpcs:test/play_" + name);
        NpcDefinition changed = new NpcDefinition(id, name);
        changed.getDisplay().setModelSize(size);
        service.deleteNpc(id);
        service.createNpc(changed);
    }

    private static void assertHitbox(GameTestHelper helper, StoryNpcEntity npc, float width, float height) {
        var box = npc.getBoundingBox();
        helper.assertTrue(Math.abs(box.getXsize() - width) < 0.01 && Math.abs(box.getYsize() - height) < 0.01
                        && Math.abs(npc.getBbHeight() - height) < 0.01,
                "hitbox should be " + width + " x " + height + ", is " + box.getXsize() + " x " + box.getYsize());
    }

    /** What the NPC said to the player so far. A mock client has no bubbles, so it gets the lines as chat. */
    private static List<String> heard(ServerPlayer player, StoryNpcEntity npc) {
        var channel = (io.netty.channel.embedded.EmbeddedChannel) player.connection.getConnection().channel();
        channel.runPendingTasks();
        return channel.outboundMessages().stream()
                .filter(ClientboundSystemChatPacket.class::isInstance)
                .map(packet -> ((ClientboundSystemChatPacket) packet).content())
                .filter(text -> text.getContents() instanceof TranslatableContents said
                        && said.getKey().equals("message.storynpcs.npc_says")
                        && said.getArgs()[0].equals(npc.getName()))
                .map(text -> String.valueOf(((TranslatableContents) text.getContents()).getArgs()[1])).toList();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "builder")
    public static void builderPutsUpItsBuilding(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        String building = "bakery";
        StoryNpcEntity npc = npc(helper, "mason", def -> {
            var job = new com.storynpcs.domain.job.JobConfig(com.storynpcs.domain.job.JobType.BUILDER);
            job.setBuildSchematicId(NamespacedId.of("storynpcs", building));
            job.setBuildMaintain(false);
            def.setJob(job);
        });
        // Alone in the sky, so the house does not land on the other tests.
        npc.setNoGravity(true);
        BlockPos site = helper.absolutePos(BlockPos.ZERO).offset(-600, 60, 200);
        for (int x = -1; x <= 2; x++) {
            for (int z = -1; z <= 2; z++) {
                helper.getLevel().setChunkForced((site.getX() >> 4) + x, (site.getZ() >> 4) + z, true);
            }
        }
        npc.snapTo(site.getX() + 0.5, site.getY(), site.getZ() + 0.5);
        helper.succeedWhen(() -> {
            int blocks = 0;
            for (BlockPos pos : BlockPos.betweenClosed(site, site.offset(8, 6, 8))) {
                if (!helper.getLevel().getBlockState(pos).isAir()) blocks++;
            }
            helper.assertTrue(blocks > 20, "the house goes up, " + blocks + " blocks so far");
            npc.discard();
        });
    }

    // ---- fighting and placing ----

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void onlyNpcsThatAreNotEnemiesTolerateAStrayHit(GameTestHelper helper) {
        StoryNpcEntity goblin = npc(helper, "goblin", def -> {
            def.getAi().setAttackOnSight(true);
            def.setFactionId(NamespacedId.of("storynpcs:goblins"));
        });
        StoryNpcEntity villager = npc(helper, "peaceful", def -> { });
        withPlayer(helper, player -> {
            long now = helper.getLevel().getGameTime();
            com.storynpcs.ai.combat.WitnessProtectionManager.handleDirectNpcHit(goblin, player, now);
            com.storynpcs.ai.combat.WitnessProtectionManager.handleDirectNpcHit(villager, player, now);
            helper.assertTrue(goblin.getThreatManager().getCurrentTarget().isPresent(),
                    "an enemy fights back on the first hit");
            helper.assertTrue(villager.getThreatManager().getCurrentTarget().isEmpty(),
                    "a peaceful NPC forgives the first hit");
            leave(player);
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void spawnedNpcStandsInFrontOfThePlayerAndFacesThem(GameTestHelper helper) {
        StoryNpcEntity template = npc(helper, "placed", def -> { });
        String id = template.getDefinitionId();
        template.discard();
        withPlayer(helper, player -> {
            player.snapTo(player.getX(), player.getY() + 20, player.getZ(), 90.0F, 0.0F);
            player.level().getServer().getCommands().performPrefixedCommand(
                    player.createCommandSourceStack().withPermission(OpLevel.permissions(2)), "storynpcs npc spawn " + id);
            var found = helper.getLevel().getEntitiesOfClass(StoryNpcEntity.class,
                    player.getBoundingBox().inflate(4), e -> id.equals(e.getDefinitionId()));
            helper.assertTrue(found.size() == 1, "one NPC should appear, got " + found.size());
            StoryNpcEntity npc = found.get(0);
            var offset = npc.position().subtract(player.position());
            float yaw = net.minecraft.util.Mth.wrapDegrees(npc.getYRot());
            npc.discard();
            leave(player);
            helper.assertTrue(Math.abs(offset.x + 2) < 0.01 && Math.abs(offset.z) < 0.01,
                    "it should stand two blocks ahead, got " + offset);
            helper.assertTrue(Math.abs(yaw + 90) < 1, "it should face the player, got " + yaw);
            helper.succeed();
        });
    }

    // ---- staying in the world ----

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void defeatedNpcComesBackToItsPost(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "respawning", def -> def.getStats().setRespawnTimeSeconds(1));
        npc.hurt(npc.damageSources().generic(), Float.MAX_VALUE);
        helper.assertFalse(npc.isAlive(), "the NPC should die first");
        helper.runAfterDelay(60, () -> helper.succeedWhen(() -> {
            helper.assertFalse(npc.isRemoved(), "a respawning NPC must not be deleted with its corpse");
            helper.assertTrue(npc.isAlive() && !npc.isHiddenDefeat(), "the NPC should be back");
            helper.assertTrue(npc.getHealth() == npc.getMaxHealth(), "it should return at full health");
            helper.assertTrue(npc.deathTime == 0, "it must not stay in the death pose");
        }));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void npcWithoutRespawnTimeStaysDead(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "mortal", def -> def.getStats().setRespawnTimeSeconds(0));
        npc.hurt(npc.damageSources().generic(), Float.MAX_VALUE);
        helper.succeedWhen(() -> helper.assertTrue(npc.isRemoved(), "a final death removes the NPC"));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void placedNpcSurvivesPlayersWalkingAway(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "settled", def -> { });
        withPlayer(helper, player -> {
            player.teleportTo(npc.getX() + 400, npc.getY(), npc.getZ());
            for (int i = 0; i < 2000; i++) {
                npc.checkDespawn();
            }
            helper.assertFalse(npc.isRemoved(), "a placed NPC must never despawn");
            leave(player);
            helper.succeed();
        });
    }

    /** Item-merging and vacuum mods empty a dropped stack the moment it enters the world. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void dropsSurviveModsThatCollectItemsAtOnce(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "looted", def -> {
            var inventory = new com.storynpcs.domain.npc.NpcInventory();
            inventory.setDrops(List.of(new com.storynpcs.domain.npc.NpcInventory.DropEntry(
                    com.storynpcs.domain.npc.NpcItemStack.of(NamespacedId.of("minecraft:gold_nugget"), 2, ""), 100)));
            def.setInventory(inventory);
        });
        var area = npc.getBoundingBox().inflate(3);
        int[] collected = {0};
        Consumer<net.neoforged.neoforge.event.entity.EntityJoinLevelEvent> vacuum = event -> {
            if (event.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity item
                    && area.contains(item.position())) {
                collected[0] += item.getItem().getCount();
                item.getItem().setCount(0);
            }
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                net.neoforged.neoforge.event.entity.EntityJoinLevelEvent.class, vacuum);
        try {
            npc.hurt(npc.damageSources().generic(), Float.MAX_VALUE);
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(vacuum);
        }
        helper.assertTrue(collected[0] == 2, "the drop should have been collected once, got " + collected[0]);
        helper.succeed();
    }

    private static final String OLD_SWORD_TAG = "{Damage:100,Enchantments:[{id:\"minecraft:sharpness\",lvl:5s},"
            + "{id:\"minecraft:sweeping\",lvl:3s}],display:{Name:'{\"text\":\"Dawnbreaker\"}'}}";

    /** A vault from a Minecraft 1.20.1 world holds items in the format of that version. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void bankItemsFromMinecraft1201KeepTheirData(GameTestHelper helper) {
        withPlayer(helper, player -> {
            StoryNpcs mod = StoryNpcsAccess.mod(player);
            var bank = mod.getBankRepository();
            bank.transact(player.getUUID(), vault -> {
                vault.deposit(0, 0, "minecraft:netherite_sword", 1,
                        "{Count:1b,id:\"minecraft:netherite_sword\",tag:" + OLD_SWORD_TAG + "}");
                vault.deposit(0, 1, "minecraft:paper", 16,
                        "{Count:16b,id:\"minecraft:paper\",tag:{display:{Name:'{\"text\":\"Ticket\"}'}}}");
                vault.deposit(0, 2, "minecraft:scute", 5, null); // now minecraft:turtle_scute
                return com.storynpcs.persistence.BankRepository.BankMutation.changed(true);
            });
            for (int slot = 0; slot < 3; slot++) {
                var result = mod.getApplicationService().withdrawAndDeliverFromBank(player.getUUID(), bank, 0, slot);
                helper.assertTrue(result.accepted(), "slot " + slot + ": " + result);
            }
            var inventory = player.getInventory();
            assertDawnbreaker(helper, inventory.getNonEquipmentItems().stream()
                    .filter(i -> i.is(Items.NETHERITE_SWORD)).findFirst().orElseThrow());
            ItemStack paper = inventory.getNonEquipmentItems().stream().filter(i -> i.is(Items.PAPER)).findFirst().orElseThrow();
            helper.assertTrue(paper.getCount() == 16 && paper.getHoverName().getString().equals("Ticket"),
                    "paper is " + paper + " " + paper.getComponentsPatch());
            helper.assertTrue(inventory.countItem(Items.TURTLE_SCUTE) == 5, "renamed item");
            leave(player);
            helper.succeed();
        });
    }

    /** An NPC file from Minecraft 1.20.1 holds the item tag of that version. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void npcItemsFromMinecraft1201KeepTheirData(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "moved", def -> {
            var inventory = new com.storynpcs.domain.npc.NpcInventory();
            inventory.equip(com.storynpcs.domain.npc.NpcInventory.ItemSlot.RIGHT_HAND,
                    com.storynpcs.domain.npc.NpcItemStack.of(
                            NamespacedId.of("minecraft:netherite_sword"), 1, OLD_SWORD_TAG));
            inventory.equip(com.storynpcs.domain.npc.NpcInventory.ItemSlot.CHESTPLATE,
                    com.storynpcs.domain.npc.NpcItemStack.of(NamespacedId.of("minecraft:leather_chestplate"), 1,
                            "{Damage:0,display:{color:16711680}}"));
            def.setInventory(inventory);
        });
        npc.applyDefinition();
        assertDawnbreaker(helper, npc.getMainHandItem());
        var color = npc.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST)
                .get(net.minecraft.core.component.DataComponents.DYED_COLOR);
        helper.assertTrue(color != null && color.rgb() == 0xFF0000, "tunic color is " + color);

        // The current format still works, and a mistake in it is not hidden in custom data.
        var registries = helper.getLevel().registryAccess();
        ItemStack stack = new ItemStack(Items.STONE);
        com.storynpcs.item.SavedItemData.apply(registries, stack, "{\"minecraft:custom_name\":\"\\\"Rock\\\"\"}");
        helper.assertTrue(stack.getHoverName().getString().equals("Rock"), "name is " + stack.getHoverName());
        ItemStack plain = new ItemStack(Items.STONE);
        try {
            com.storynpcs.item.SavedItemData.apply(registries, plain, "{\"minecraft:custom_nam\":\"x\"}");
            helper.fail("a wrong component name should be reported");
        } catch (IllegalStateException expected) {
            helper.assertTrue(plain.getComponentsPatch().isEmpty(), "the item stays plain");
        }
        helper.succeed();
    }

    private static void assertDawnbreaker(GameTestHelper helper, ItemStack sword) {
        var sharpness = helper.getLevel().registryAccess().holderOrThrow(
                net.minecraft.world.item.enchantment.Enchantments.SHARPNESS);
        helper.assertTrue(sword.getHoverName().getString().equals("Dawnbreaker")
                        && sword.getEnchantmentLevel(sharpness) == 5 && sword.getDamageValue() == 100,
                "sword is " + sword + " " + sword.getComponentsPatch());
    }

    /** Reaching the end of a path in the tick a newer one is queued used to crash the server. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void pathMayEndWhileANewOneIsQueued(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "runner", def -> { });
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(npc.onGround(), "the NPC should stand on the floor");
            var navigation = npc.getNavigation();
            var here = npc.blockPosition();
            var lastNode = new net.minecraft.world.level.pathfinder.Node(here.getX(), here.getY(), here.getZ());
            navigation.moveTo(new net.minecraft.world.level.pathfinder.Path(
                    java.util.List.of(lastNode), here, true), 1.0);
            navigation.moveTo(npc.getX() + 1, npc.getY(), npc.getZ(), 1.0);
            navigation.tick();
            helper.assertTrue(navigation.getPath() != null && navigation.getPath().isDone(),
                    "the first path should have ended in this tick");
            helper.assertFalse(navigation.isDone(), "the queued request still counts as under way");
            helper.succeed();
        });
    }

    // ---- companions ----

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void companionIsHiredOrderedAndDismissed(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "mercenary", def -> def.setCompanion(new CompanionProfile()));
        var service = StoryNpcsAccess.mod(npc).getApplicationService();
        withPlayer(helper, player -> {
            UUID id = player.getUUID();
            NamespacedId npcId = NamespacedId.of(npc.getDefinitionId());
            helper.assertTrue(npc.isHireable(), "a companion NPC should be for hire");
            hire(helper, npc, player);
            helper.assertFalse(npc.isHireable(), "a hired companion is taken");
            helper.assertTrue(npc.getFollowerRole().getState() == FollowerRole.State.FOLLOWING,
                    "a new companion follows");
            helper.runAfterDelay(5, () -> {
                helper.assertTrue(npc.holdPost() == null, "a following companion has no post");
                service.mutateFollowerState(FollowerStateMutationRequest.setState("player", id, id, npcId,
                        FollowerRole.State.STAYING, UUID.randomUUID()), npc.getFollowerRole());
            });
            helper.runAfterDelay(10, () -> {
                helper.assertTrue(npc.holdPost() != null, "stay pins the current spot");
                helper.assertTrue(service.mutateFollowerState(FollowerStateMutationRequest.release(
                        "player", id, id, npcId, UUID.randomUUID()), npc.getFollowerRole()).applied(),
                        "the owner can dismiss");
            });
            helper.runAfterDelay(15, () -> {
                helper.assertTrue(npc.isHireable(), "a dismissed companion is for hire again");
                leave(player);
                helper.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void companionAttacksWhatItsOwnerFights(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "bodyguard", def -> def.setCompanion(new CompanionProfile()));
        withPlayer(helper, player -> {
            hire(helper, npc, player);
            var husk = helper.spawn(EntityType.HUSK, new BlockPos(2, 1, 2));
            husk.setNoAi(true);
            husk.hurt(player.damageSources().playerAttack(player), 1.0f);
            helper.succeedWhen(() -> {
                helper.assertTrue(npc.getTarget() == husk || husk.getHealth() < husk.getMaxHealth() - 1.5f,
                        "the companion should join the fight");
                husk.discard();
                leave(player);
            });
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void companionStateSurvivesSaving(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "loyal", def -> def.setCompanion(new CompanionProfile()));
        withPlayer(helper, player -> {
            hire(helper, npc, player);
            helper.runAfterDelay(5, () -> {
                npc.getFollowerRole().setState(FollowerRole.State.GUARDING);
                helper.runAfterDelay(5, () -> {
                    var problems = net.minecraft.util.ProblemReporter.DISCARDING;
                    var registries = helper.getLevel().registryAccess();
                    var saved = TagValueOutput.createWithContext(problems, registries);
                    npc.saveWithoutId(saved);
                    StoryNpcEntity loaded = StoryNpcRegistry.STORY_NPC.get().create(helper.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                    loaded.load(TagValueInput.create(problems, registries, saved.buildResult()));
                    helper.assertTrue(loaded.getFollowerRole() != null
                            && loaded.getFollowerRole().isOwnedBy(player.getUUID()), "the owner is saved");
                    helper.assertTrue(loaded.getFollowerRole().getState() == FollowerRole.State.GUARDING,
                            "the order is saved");
                    helper.assertTrue(npc.holdPost().equals(loaded.holdPost()), "the guard post is saved");
                    leave(player);
                    helper.succeed();
                });
            });
        });
    }

    // ---- fighting side by side ----

    /** Each test has its own factions: guards see the raiders of the test next door, and would fight those. */
    private static NamespacedId faction(GameTestHelper helper, String name) {
        BlockPos corner = helper.absolutePos(BlockPos.ZERO);
        return NamespacedId.of("storynpcs:test/play_" + name + "_"
                + Integer.toHexString(corner.getX()) + "_" + Integer.toHexString(corner.getZ()));
    }

    private static StoryNpcEntity raider(GameTestHelper helper, String name) {
        NamespacedId raiders = faction(helper, "raiders");
        // Like the goblins of the demo scene, the raiders hate every player from the start.
        StoryNpcsAccess.mod(helper.getLevel()).getApplicationService().saveFaction(
                new com.storynpcs.domain.faction.Faction(raiders, "Raiders", 0, 500, 1500));
        StoryNpcEntity raider = npc(helper, name, def -> {
            def.setFactionId(raiders);
            def.getStats().setMaxHealth(1000);
        });
        raider.setNoAi(true);
        return raider;
    }

    private static StoryNpcEntity guard(GameTestHelper helper, String name) {
        NamespacedId guards = faction(helper, "guards");
        StoryNpcsAccess.mod(helper.getLevel()).getApplicationService().createFaction(guards, "Guards");
        return npc(helper, name, def -> {
            def.setFactionId(guards);
            def.getStats().setMaxHealth(1000);
            def.getAi().setAttackOnSight(true);
            def.getAi().setTargetFactionIds(Set.of(faction(helper, "raiders")));
            def.getAi().setStrikeTolerance(0);
        });
    }

    private static boolean fights(StoryNpcEntity npc, net.minecraft.world.entity.Entity foe) {
        return npc.getThreatManager().getCurrentTarget().filter(foe.getUUID()::equals).isPresent();
    }

    /** What the server does for one swing of a sword with a sweep, for a fake player whose hits need no aim. */
    private static void swing(ServerPlayer player, StoryNpcEntity aimedAt, StoryNpcEntity beside) {
        hit(player, aimedAt);
        hit(player, beside);
        player.setLastHurtMob(aimedAt);
    }

    /** Whoever hunted the raiders also attacked every player the raiders hate. */
    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "side_by_side")
    public static void guardLeavesPlayersAloneWhomItsEnemiesHate(GameTestHelper helper) {
        StoryNpcEntity guard = guard(helper, "calm_guard");
        withSurvivalPlayer(helper, player -> {
            helper.onEachTick(() -> helper.assertFalse(guard.getThreatManager().getThreatTable()
                    .containsKey(player.getUUID()), "the guard must not attack the player"));
            helper.runAfterDelay(60, () -> {
                leave(player);
                helper.succeed();
            });
        });
    }

    /**
     * Somebody deletes an NPC while it is busy, by a command or with a file: the NPC in the world
     * has no definition from then on. A fighter used to stop the whole server. Tried with every job and tactic.
     */
    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "deleted")
    public static void npcsThatAreDeletedWhileBusyDoNotStopTheServer(GameTestHelper helper) {
        StoryNpcEntity foe = raider(helper, "deleted_foe");
        List<StoryNpcEntity> busy = new java.util.ArrayList<>();
        for (var tactic : com.storynpcs.domain.npc.NpcAi.TacticalBehavior.values()) {
            busy.add(npc(helper, "deleted_" + tactic.name().toLowerCase(java.util.Locale.ROOT), def -> {
                def.getAi().setTacticalBehavior(tactic);
                def.getAi().setSprintToTarget(true);
                def.getAi().setLeapAtTarget(true);
            }));
        }
        busy.add(npc(helper, "deleted_archer", def -> {
            def.getStats().getRanged().setEnabled(true);
            def.getStats().getRanged().setDamage(1);
        }));
        for (StoryNpcEntity fighter : busy) fighter.getThreatManager().addThreat(foe.getUUID(), 100_000);
        for (var job : com.storynpcs.domain.job.JobType.values()) {
            busy.add(npc(helper, "deleted_" + job.name().toLowerCase(java.util.Locale.ROOT),
                    def -> def.setJob(new com.storynpcs.domain.job.JobConfig(job))));
        }
        for (var movement : com.storynpcs.domain.npc.NpcAi.MovementType.values()) {
            busy.add(npc(helper, "deleted_mover_" + movement.name().toLowerCase(java.util.Locale.ROOT), def -> {
                def.getAi().setMovementType(movement);
                def.getAi().setShelterIndoors(true);
                def.getAi().setSeekShade(true);
                def.getAi().setWatchClosest(true);
                def.getAi().setAttackOnSight(true);
            }));
        }
        withSurvivalPlayer(helper, player -> helper.startSequence()
                .thenExecuteAfter(25, () -> {
                    helper.assertTrue(busy.get(0).isAggressive(), "the first one should be in a fight");
                    for (StoryNpcEntity npc : busy) {
                        StoryNpcsAccess.mod(npc).getApplicationService().deleteNpc(NamespacedId.of(npc.getDefinitionId()));
                        helper.assertTrue(npc.getDefinition().isEmpty(), npc.getDefinitionId() + " should be gone");
                    }
                })
                .thenExecuteAfter(60, () -> {
                    for (StoryNpcEntity npc : busy) npc.hurtServer(helper.getLevel(), npc.damageSources().mobAttack(foe), 1);
                })
                .thenExecuteAfter(20, () -> {
                    for (StoryNpcEntity npc : busy) npc.kill(helper.getLevel());
                    leave(player);
                })
                .thenSucceed());
    }

    /** Slimes, phantoms and hoglins are hostile without being a Monster, and guards used to look past them. */
    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "guard_slime")
    public static void guardJobFightsASlime(GameTestHelper helper) {
        StoryNpcEntity guard = npc(helper, "slime_guard",
                def -> def.setJob(new com.storynpcs.domain.job.JobConfig(com.storynpcs.domain.job.JobType.GUARD)));
        var slime = helper.spawn(EntityType.SLIME, new BlockPos(2, 1, 2));
        slime.setNoAi(true);
        slime.setPersistenceRequired();
        withSurvivalPlayer(helper, player -> helper.succeedWhen(() -> {
            helper.assertTrue(!slime.isAlive() || fights(guard, slime), "the guard should fight the slime");
            slime.discard();
            leave(player);
        }));
    }

    /** One guard used to take the boss while the others stood by. */
    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "side_by_side")
    public static void everyGuardFightsALoneBoss(GameTestHelper helper) {
        StoryNpcEntity boss = raider(helper, "lone_boss");
        List<StoryNpcEntity> guards = List.of(guard(helper, "squad_1"), guard(helper, "squad_2"),
                guard(helper, "squad_3"));
        withSurvivalPlayer(helper, player -> helper.succeedWhen(() -> {
            for (StoryNpcEntity guard : guards) {
                helper.assertTrue(fights(guard, boss), guard.getDefinitionId() + " should fight the boss");
            }
            leave(player);
        }));
    }

    /** The sweep of a sword used to turn the guards around it against the player. */
    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "side_by_side")
    public static void sweepingSwordDoesNotTurnAGuard(GameTestHelper helper) {
        StoryNpcEntity boss = raider(helper, "swept_boss");
        StoryNpcEntity guard = guard(helper, "swept_guard");
        withSurvivalPlayer(helper, player -> {
            swing(player, boss, guard); // before the guard has even seen the boss
            helper.assertFalse(fights(guard, player), "the first sweep must not turn the guard");
            for (int i = 1; i <= 8; i++) {
                helper.runAfterDelay(i * 13L, () -> swing(player, boss, guard));
            }
            helper.runAfterDelay(110, () -> {
                helper.assertTrue(guard.getHealth() == guard.getMaxHealth(), "a sweep spares the guard");
                helper.assertTrue(fights(guard, boss), "the guard should still fight the boss");
                helper.assertFalse(guard.getThreatManager().getThreatTable().containsKey(player.getUUID()),
                        "the guard should hold nothing against the player");
                leave(player);
                helper.succeed();
            });
        });
    }

    /** Allies step in front of each other; the gap between two enemies must not count either. */
    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "side_by_side")
    public static void hitsBetweenComradesAreForgivenOnlyAroundTheFight(GameTestHelper helper) {
        StoryNpcEntity boss = raider(helper, "shared_boss");
        StoryNpcEntity guard = guard(helper, "blocking_guard");
        boss.getThreatManager().setAggroDurationTicks(4000);
        withSurvivalPlayer(helper, player -> {
            guard.getThreatManager().addThreat(boss.getUUID(), 100_000);
            boss.getThreatManager().addThreat(player.getUUID(), 100_000);
            for (int i = 0; i < 6; i++) {
                hit(player, guard);
            }
            helper.assertTrue(fights(guard, boss), "a guard hit in the crush should fight on");
            boss.hurt(boss.damageSources().generic(), Float.MAX_VALUE);
            hit(player, guard);
            helper.assertFalse(fights(guard, player), "nor should it turn right after the enemy fell");
            helper.runAfterDelay(110, () -> {
                hit(player, guard);
                helper.assertTrue(guard.getThreatManager().getThreatTable().containsKey(player.getUUID()),
                        "long after the fight a hit is an attack again");
                leave(player);
                helper.succeed();
            });
        });
    }

    /** Somebody else's fight is no licence to kill the guard. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "side_by_side")
    public static void guardInItsOwnFightStillAnswersHits(GameTestHelper helper) {
        StoryNpcEntity boss = raider(helper, "strangers_boss");
        StoryNpcEntity guard = guard(helper, "betrayed_guard");
        withSurvivalPlayer(helper, player -> {
            guard.getThreatManager().addThreat(boss.getUUID(), 100);
            hit(player, guard);
            helper.assertTrue(guard.getThreatManager().getThreatTable().containsKey(player.getUUID()),
                    "a guard without tolerance should answer the first hit");
            leave(player);
            helper.succeed();
        });
    }

    private static void hit(ServerPlayer player, StoryNpcEntity npc) {
        npc.invulnerableTime = 0;
        npc.hurt(player.damageSources().playerAttack(player), 1.0f);
        player.setLastHurtMob(npc);
    }

    /** Hired companions used to answer only to monsters, never to a hostile NPC their owner hits. */
    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "side_by_side")
    public static void companionJoinsItsOwnerAgainstABossNpc(GameTestHelper helper) {
        StoryNpcEntity boss = raider(helper, "provoked_boss");
        boss.getDefinition().orElseThrow().getAi().setStrikeTolerance(0);
        StoryNpcEntity companion = npc(helper, "sword_for_hire", def -> def.setCompanion(new CompanionProfile()));
        withSurvivalPlayer(helper, player -> {
            hire(helper, companion, player);
            swing(player, boss, companion);
            helper.assertTrue(fights(companion, boss), "the companion should fight the boss");
            helper.assertTrue(companion.getHealth() == companion.getMaxHealth(), "a sweep spares the companion");
            leave(player);
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "side_by_side")
    public static void companionStepsInBeforeTheFirstBlow(GameTestHelper helper) {
        StoryNpcEntity boss = raider(helper, "stalking_boss");
        StoryNpcEntity companion = npc(helper, "watchful", def -> def.setCompanion(new CompanionProfile()));
        withSurvivalPlayer(helper, player -> {
            companion.getThreatManager().addThreat(player.getUUID(), 100);
            hire(helper, companion, player);
            boss.getThreatManager().addThreat(player.getUUID(), 1000);
            helper.succeedWhen(() -> {
                helper.assertTrue(fights(companion, boss), "the companion should go for whoever is after its owner");
                companion.getThreatManager().addThreat(player.getUUID(), 5000);
                helper.assertTrue(fights(companion, boss), "a companion never turns on its owner");
                leave(player);
            });
        });
    }

    // ---- transporters ----

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void transporterTakesPlayersToAnUnloadedPlace(GameTestHelper helper) {
        NamespacedId harbor = NamespacedId.of("storynpcs:test/far_harbor");
        NamespacedId notOffered = NamespacedId.of("storynpcs:test/not_offered");
        BlockPos far = helper.absolutePos(BlockPos.ZERO).offset(3000, 0, 3000);
        var level = helper.getLevel();
        StoryNpcs mod = StoryNpcsAccess.mod(level);
        var service = mod.getApplicationService();
        // A solid landing spot; its chunk may unload again before the trip.
        level.setBlockAndUpdate(far.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(far, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(far.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        for (NamespacedId id : List.of(harbor, notOffered)) {
            mod.getRegistry().registerTransportLocation(new TransportLocation(id, "Far Harbor",
                    level.dimension().identifier().toString(), far.getX() + 0.5, far.getY(), far.getZ() + 0.5));
        }
        StoryNpcEntity npc = npc(helper, "ferryman",
                def -> def.setTransporter(new TransporterRole(Set.of(harbor), 0)));
        withPlayer(helper, player -> {
            var role = npc.getDefinition().orElseThrow().getTransporter();
            var refused = service.requestTransport(trip(player), notOffered, role);
            helper.assertFalse(refused.approved(), "an NPC only sells its own destinations");
            var remote = service.requestTransport(trip(player), harbor);
            helper.assertTrue(remote.approved() == OpLevel.has(player, 2),
                    "without the NPC only operators may travel: " + remote.detail());
            player.teleportTo(npc.getX(), npc.getY(), npc.getZ());
            var result = service.requestTransport(trip(player), harbor, role);
            helper.assertTrue(result.approved(), "the trip should succeed: " + result.detail());
            helper.assertTrue(player.blockPosition().distManhattan(far) <= 2,
                    "the player should arrive, is at " + player.blockPosition());
            leave(player);
            helper.succeed();
        });
    }

    /** Otherwise the server stops to generate the old position in the new dimension. */
    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void tripToAnotherDimensionForgetsTheOldFloor(GameTestHelper helper) {
        var nether = helper.getLevel().getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        helper.assertTrue(nether != null, "the test server should have a Nether");
        BlockPos landing = new BlockPos(0, 100, 0);
        nether.setBlockAndUpdate(landing.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        nether.setBlockAndUpdate(landing, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        nether.setBlockAndUpdate(landing.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        NamespacedId id = NamespacedId.of("storynpcs:test/nether_camp");
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        mod.getRegistry().registerTransportLocation(new TransportLocation(id, "Nether Camp",
                nether.dimension().identifier().toString(), 0.5, landing.getY(), 0.5));
        StoryNpcEntity npc = npc(helper, "nether_guide",
                def -> def.setTransporter(new TransporterRole(Set.of(id), 0)));
        withPlayer(helper, player -> {
            BlockPos oldFloor = player.blockPosition().below();
            player.mainSupportingBlockPos = java.util.Optional.of(oldFloor);
            var result = mod.getApplicationService().requestTransport(trip(player), id,
                    npc.getDefinition().orElseThrow().getTransporter());
            helper.assertTrue(result.approved() && player.level() == nether,
                    "the trip should succeed: " + result.detail());
            BlockPos floor = player.getOnPos();
            leave(player);
            helper.assertTrue(floor.distManhattan(landing) <= 2,
                    "the player should stand at the landing, not at " + floor);
            helper.succeed();
        });
    }

    // ---- quests that notice what you do ----

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void killQuestCountsMatchingKills(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        NamespacedId quest = quest(helper, mod, "kill", objective("kill",
                QuestObjective.Type.KILL_ENTITY, "minecraft:husk", 2));
        withPlayer(helper, player -> {
            start(helper, mod, player, quest);
            var pig = helper.spawn(EntityType.PIG, new BlockPos(1, 1, 1));
            pig.hurt(player.damageSources().playerAttack(player), Float.MAX_VALUE);
            helper.assertTrue(count(mod, player, quest, "kill") == 0, "a pig is not a husk");
            for (int i = 0; i < 2; i++) {
                var husk = helper.spawn(EntityType.HUSK, new BlockPos(1, 1, 1));
                husk.hurt(player.damageSources().playerAttack(player), Float.MAX_VALUE);
            }
            helper.assertTrue(completed(mod, player, quest), "two husks finish the quest");
            leave(player);
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void companionKillsCountForTheOwner(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "slayer", def -> def.setCompanion(new CompanionProfile()));
        StoryNpcs mod = StoryNpcsAccess.mod(npc);
        NamespacedId quest = quest(helper, mod, "companion_kill", objective("kill",
                QuestObjective.Type.KILL_ENTITY, "minecraft:husk", 1));
        withPlayer(helper, player -> {
            hire(helper, npc, player);
            start(helper, mod, player, quest);
            var husk = helper.spawn(EntityType.HUSK, new BlockPos(2, 1, 1));
            husk.hurt(npc.damageSources().mobAttack(npc), Float.MAX_VALUE);
            helper.assertTrue(completed(mod, player, quest), "your companion's kill is your kill");
            leave(player);
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void deliveryQuestTakesItemsWhenTalking(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "baker", def -> { });
        StoryNpcs mod = StoryNpcsAccess.mod(npc);
        QuestObjective wheat = objective("wheat", QuestObjective.Type.COLLECT_ITEM, "minecraft:wheat", 3);
        wheat.setConsume(true);
        NamespacedId quest = quest(helper, mod, "delivery", wheat,
                objective("report", QuestObjective.Type.TALK_TO_NPC, npc.getDefinitionId(), 1));
        var mark = new com.storynpcs.domain.npc.NpcMark(1, 0xFFFF00, "!");
        mark.setQuest(quest);
        npc.getDefinition().orElseThrow().setMarks(List.of(mark));
        withPlayer(helper, player -> {
            var tracker = mod.getQuestWorldTracker();
            helper.assertFalse(tracker.marksFor(player).closedQuests().contains(quest.toString()),
                    "the mark shows while the quest can be accepted");
            start(helper, mod, player, quest);
            helper.assertTrue(tracker.marksFor(player).closedQuests().contains(quest.toString()),
                    "the mark hides once the quest is accepted");
            helper.assertFalse(tracker.marksFor(player).turnIns().contains(npc.getDefinitionId()),
                    "nothing to hand in yet");
            player.snapTo(npc.getX(), npc.getY(), npc.getZ());
            npc.interact(player, InteractionHand.MAIN_HAND, npc.position());
            helper.assertTrue(count(mod, player, quest, "report") == 0,
                    "reporting back does not count before the work is done");
            player.getInventory().add(new ItemStack(Items.WHEAT, 5));
            helper.assertTrue(tracker.marksFor(player).turnIns().contains(npc.getDefinitionId()),
                    "with the items in hand the NPC waits for the player");
            helper.runAfterDelay(45, () -> {
                helper.assertTrue(player.getInventory().countItem(Items.WHEAT) == 5,
                        "items stay with the player until the hand-over");
                npc.interact(player, InteractionHand.MAIN_HAND, npc.position());
                helper.assertTrue(completed(mod, player, quest), "handing over finishes the quest");
                helper.assertTrue(player.getInventory().countItem(Items.WHEAT) == 2,
                        "exactly three wheat are taken");
                leave(player);
                helper.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void gatherAndVisitQuestTracksOnItsOwn(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        BlockPos spot = helper.absolutePos(new BlockPos(1, 1, 1));
        NamespacedId quest = quest(helper, mod, "errand",
                objective("apples", QuestObjective.Type.COLLECT_ITEM, "minecraft:apple", 2),
                objective("spot", QuestObjective.Type.VISIT_LOCATION,
                        spot.getX() + "," + spot.getY() + "," + spot.getZ() + ",4", 1));
        withPlayer(helper, player -> {
            player.setNoGravity(true);
            player.snapTo(spot.getX() + 60, spot.getY(), spot.getZ());
            start(helper, mod, player, quest);
            player.getInventory().add(new ItemStack(Items.APPLE, 2));
            helper.runAfterDelay(45, () -> {
                helper.assertTrue(count(mod, player, quest, "apples") == 2, "carried apples count");
                helper.assertTrue(count(mod, player, quest, "spot") == 0, "not there yet");
                player.snapTo(spot.getX(), spot.getY(), spot.getZ());
                helper.succeedWhen(() -> {
                    helper.assertTrue(completed(mod, player, quest), "arriving finishes the quest");
                    helper.assertTrue(player.getInventory().countItem(Items.APPLE) == 2, "apples are kept");
                    leave(player);
                });
            });
        });
    }

    // ---- the first minute ----

    /** Runs in its own batch: installing the demo reloads every definition from disk. */
    @GameTest(template = TEMPLATE, timeoutTicks = 600, batch = "quickstart")
    public static void quickstartBuildsAndRemovesTheDemoScene(GameTestHelper helper) {
        withPlayer(helper, player -> {
            // Alone in the sky, so the scene does not touch the other tests.
            var level = helper.getLevel();
            BlockPos floor = helper.absolutePos(BlockPos.ZERO).offset(-600, 120, 0);
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 4; z++) {
                    level.setChunkForced((floor.getX() >> 4) + x, (floor.getZ() >> 4) + z, true);
                }
            }
            for (BlockPos pos : BlockPos.betweenClosed(floor.offset(-6, 0, -6), floor.offset(6, 0, 32))) {
                level.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            }
            player.snapTo(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5, 0.0F, 0.0F);
            var commands = level.getServer().getCommands();
            var source = player.createCommandSourceStack().withPermission(OpLevel.permissions(2));
            // Loading takes a few ticks, more on a busy machine, and NPCs in a chunk that is
            // still loading cannot be found yet.
            helper.startSequence().thenWaitUntil(() -> {
                for (int x = -2; x <= 2; x++) {
                    for (int z = -2; z <= 4; z++) {
                        helper.assertTrue(level.isPositionEntityTicking(floor.offset(x * 16, 0, z * 16)),
                                "the ground of the demo scene is still loading");
                    }
                }
            }).thenExecute(() -> {
                player.snapTo(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5, 0.0F, 0.0F);
                commands.performPrefixedCommand(source, "storynpcs quickstart");
                // Running it again reuses the scene and never duplicates it.
                commands.performPrefixedCommand(source, "storynpcs quickstart");
                var area = net.minecraft.world.phys.AABB.encapsulatingFullBlocks(
                        floor.offset(-20, -10, -20), floor.offset(20, 10, 45));
                var names = level.getEntitiesOfClass(StoryNpcEntity.class, area).stream()
                        .map(StoryNpcEntity::getDefinitionId).sorted().toList();
                helper.assertTrue(names.equals(List.of("storynpcs:goblin_raider", "storynpcs:goblin_raider",
                        "storynpcs:goblin_raider", "storynpcs:guard_captain", "storynpcs:mercenary",
                        "storynpcs:merchant")), "unexpected demo scene: " + names);
                commands.performPrefixedCommand(source, "storynpcs quickstart remove");
                helper.assertTrue(level.getEntitiesOfClass(StoryNpcEntity.class, area).isEmpty(),
                        "the demo scene should be gone");
                // A cliff where the cast wants to stand: everybody finds a place beside it,
                // and nobody stands inside the player.
                for (BlockPos pos : BlockPos.betweenClosed(floor.offset(-6, 1, 3), floor.offset(6, 7, 6))) {
                    level.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                }
                commands.performPrefixedCommand(source, "storynpcs quickstart");
                var cast = level.getEntitiesOfClass(StoryNpcEntity.class, area);
                helper.assertTrue(cast.size() == 6, "six demo NPCs should fit beside a cliff, not " + cast.size());
                for (StoryNpcEntity npc : cast) {
                    helper.assertFalse(npc.getBoundingBox().intersects(player.getBoundingBox()),
                            npc.getDefinitionId() + " stands inside the player");
                    helper.assertTrue(level.noCollision(npc), npc.getDefinitionId() + " stands inside the rock");
                }
                commands.performPrefixedCommand(source, "storynpcs quickstart remove");
                leave(player);
            }).thenSucceed();
        });
    }

    /** A reward that does not fit is announced, waits, and comes with one command: no postman needed. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aRewardThatDoesNotFitWaitsForThePlayer(GameTestHelper helper) {
        waitsUntil(helper, "full_bag", "storynpcs mail collect");
    }

    /** The mailbox window lists letters only: it must not say "empty" and keep quiet about the cakes. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aMailboxHandsOverWhatDidNotFit(GameTestHelper helper) {
        waitsUntil(helper, "full_bag_mailbox", "storynpcs panel mail");
    }

    private static void waitsUntil(GameTestHelper helper, String quest, String command) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        NamespacedId id = quest(helper, mod, quest, objective("cake", QuestObjective.Type.CUSTOM, "cake", 1));
        mod.getRegistry().getQuest(id).orElseThrow().setRewards(List.of(new com.storynpcs.domain.quest.QuestReward(
                com.storynpcs.domain.quest.QuestReward.Type.ITEM, "minecraft:cake", 2)));
        withSurvivalPlayer(helper, player -> {
            for (int slot = 0; slot < player.getInventory().getNonEquipmentItems().size(); slot++) {
                player.getInventory().getNonEquipmentItems().set(slot, new ItemStack(Items.DIRT, 64));
            }
            start(helper, mod, player, id);
            var result = mod.getApplicationService().completeQuest(player.getUUID(), id);
            helper.assertTrue(completed(mod, player, id), "the quest should be done: " + result.code());
            helper.assertTrue(mod.getApplicationService().countQuestMail(player.getUUID()) > 0,
                    "the cakes should wait for the player");
            var commands = helper.getLevel().getServer().getCommands();
            helper.startSequence().thenExecuteAfter(2, () -> {
                helper.assertTrue(told(player, "message.storynpcs.kept"), "the player should hear about the cakes");
                player.getInventory().getNonEquipmentItems().set(3, ItemStack.EMPTY);
                player.getInventory().getNonEquipmentItems().set(4, ItemStack.EMPTY);
                commands.performPrefixedCommand(player.createCommandSourceStack(), command);
                int cakes = player.getInventory().countItem(Items.CAKE);
                helper.assertTrue(cakes == 2, "the player should have 2 cakes, not " + cakes);
                helper.assertTrue(mod.getApplicationService().countQuestMail(player.getUUID()) == 0,
                        "nothing should be left waiting");
                leave(player);
            }).thenSucceed();
        });
    }

    /** Without online mode the name cache makes up an account for any name: such a letter would be lost. */
    @GameTest(template = TEMPLATE)
    public static void lettersOnlyGoToPlayersWhoWereHere(GameTestHelper helper) {
        withSurvivalPlayer(helper, player -> {
            var server = player.level().getServer();
            helper.assertTrue(player.getUUID().equals(
                            StoryNpcsNetwork.playerWhoWasHere(server, player.getScoreboardName())),
                    "a player who is here can get letters");
            helper.assertTrue(StoryNpcsNetwork.playerWhoWasHere(server, "NeverSeen") == null,
                    "nobody called NeverSeen was ever here");
            helper.assertTrue(StoryNpcsNetwork.playerWhoWasHere(server, "") == null, "a letter needs a name");
            leave(player);
            helper.succeed();
        });
    }

    private static boolean told(ServerPlayer player, String key) {
        var channel = (io.netty.channel.embedded.EmbeddedChannel) player.connection.getConnection().channel();
        channel.runPendingTasks();
        return channel.outboundMessages().stream()
                .filter(ClientboundSystemChatPacket.class::isInstance)
                .map(packet -> ((ClientboundSystemChatPacket) packet).content())
                .anyMatch(text -> text.getContents() instanceof TranslatableContents said && said.getKey().equals(key));
    }

    /**
     * The console, a command block, a mob behind {@code execute as} and an operator may all
     * change another player. A command must pass on the permission level it was run with. Runs in its own batch: a wider first batch puts
     * the other tests beside new neighbours, some of which build outside their plot.
     */
    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "commands")
    public static void commandsChangeAnotherPlayerFromEverySource(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "bystander", def -> {});
        StoryNpcs mod = StoryNpcsAccess.mod(npc);
        NamespacedId quest = quest(helper, mod, "console", objective("logs", QuestObjective.Type.CUSTOM, "logs", 8));
        String dialogue = "storynpcs:merchant_dialogue";
        withPlayer(helper, target -> withPlayer(helper, operator -> {
            target.addTag("command_target");
            var server = helper.getLevel().getServer();
            var sources = new java.util.LinkedHashMap<String, net.minecraft.commands.CommandSourceStack>();
            sources.put("console", server.createCommandSourceStack());
            sources.put("command block", server.createCommandSourceStack().withPermission(OpLevel.permissions(2)));
            sources.put("mob", server.createCommandSourceStack().withEntity(npc).withPermission(OpLevel.permissions(2)));
            sources.put("operator", operator.createCommandSourceStack().withPermission(OpLevel.permissions(2)));
            sources.forEach((name, source) -> {
                Consumer<String> run = command -> server.getCommands().performPrefixedCommand(source,
                        "storynpcs " + command + " @p[tag=command_target]");
                run.accept("quest start " + quest);
                run.accept("quest progress " + quest + " logs 3");
                run.accept("quest progress " + quest + " logs 2");
                helper.assertTrue(count(mod, target, quest, "logs") == 5, name + " should add quest progress");
                run.accept("faction set storynpcs:goblins 70");
                run.accept("dialogue markread " + dialogue);
                var progression = mod.getProgressionRepository().getOrCreate(target.getUUID());
                helper.assertTrue(progression.getFactionScore(NamespacedId.of("storynpcs:goblins"), 0) == 70,
                        name + " should set faction points");
                helper.assertTrue(progression.hasVisitedDialogueNode(NamespacedId.of(dialogue), "greeting"),
                        name + " should mark a dialogue as read");
                run.accept("dialogue unmarkread " + dialogue);
                helper.assertFalse(progression.hasVisitedDialogueNode(NamespacedId.of(dialogue), "greeting"),
                        name + " should clear the read state");
                run.accept("playerdata clear");
                helper.assertTrue(mod.getProgressionRepository().getOrCreate(target.getUUID()).getQuests().isEmpty(),
                        name + " should clear the player's data for good");
            });
            helper.assertTrue(mod.getProgressionRepository().getOrCreate(operator.getUUID()).getQuests().isEmpty(),
                    "the operator's own data stays untouched");
            leave(target);
            leave(operator);
            helper.succeed();
        }));
    }

    // ---- creator tools ----

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "soulstone")
    public static void soulstoneKeepsTheNpcInCreative(GameTestHelper helper) {
        soulstoneMovesTheNpc(helper, GameType.CREATIVE);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "soulstone")
    public static void soulstoneKeepsTheNpcInSurvival(GameTestHelper helper) {
        soulstoneMovesTheNpc(helper, GameType.SURVIVAL);
    }

    /** Clicks the way the server handles a real click: in creative the game hands the item a copy of the stack. */
    private static void soulstoneMovesTheNpc(GameTestHelper helper, GameType mode) {
        StoryNpcEntity npc = npc(helper, "moved_in_" + mode.getName(), def -> {});
        withPlayer(helper, player -> {
            var players = player.level().getServer().getPlayerList();
            // The test server gives its own operators level 0, so ask for level 2 by name.
            players.getOps().add(new ServerOpListEntry(player.nameAndId(), OpLevel.permissions(2), false));
            try {
                player.setGameMode(mode);
                player.setItemInHand(InteractionHand.MAIN_HAND,
                        new ItemStack(StoryNpcsItems.NPC_SOULSTONE.get()));
                player.interactOn(npc, InteractionHand.MAIN_HAND, Vec3.ZERO);
                helper.assertTrue(npc.isAlive(), "the first click only asks for confirmation");
                player.interactOn(npc, InteractionHand.MAIN_HAND, Vec3.ZERO);
                helper.assertTrue(npc.isRemoved(), "the second click picks the NPC up");

                BlockPos floor = helper.absolutePos(new BlockPos(1, 0, 1));
                player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(),
                        InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false));
                var placed = helper.getLevel().getEntitiesOfClass(StoryNpcEntity.class, new AABB(floor).inflate(2),
                        other -> npc.getDefinitionId().equals(other.getDefinitionId()));
                helper.assertTrue(placed.size() == 1,
                        "the stone puts the same NPC back down, found " + placed.size());
            } finally {
                players.deop(player.nameAndId());
                leave(player);
            }
            helper.succeed();
        });
    }

    // ---- fixtures ----

    private static StoryNpcEntity npc(GameTestHelper helper, String name, Consumer<NpcDefinition> setup) {
        NamespacedId id = NamespacedId.of("storynpcs:test/play_" + name);
        NpcDefinition definition = new NpcDefinition(id, name);
        setup.accept(definition);
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), new BlockPos(1, 1, 1));
        StoryNpcs mod = StoryNpcsAccess.mod(npc);
        // The test world is kept between runs; start from a clean definition.
        mod.getApplicationService().deleteNpc(id);
        mod.getApplicationService().createNpc(definition);
        npc.setDefinitionId(id.toString());
        helper.assertTrue(npc.getDefinition().isPresent(), "definition " + id + " should be created");
        return npc;
    }

    @SuppressWarnings("removal")
    private static void withPlayer(GameTestHelper helper, Consumer<ServerPlayer> body) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.snapTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1, 1.5)));
        body.accept(player);
    }

    /** Like {@link #withPlayer}, but not in creative mode, where nothing fights back. */
    private static void withSurvivalPlayer(GameTestHelper helper, Consumer<ServerPlayer> body) {
        // A name of their own: tests run side by side, and some find players by name.
        UUID id = UUID.randomUUID();
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(
                new com.mojang.authlib.GameProfile(id, "fighter-" + id.toString().substring(0, 8)), false);
        var server = helper.getLevel().getServer();
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(),
                cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.snapTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1, 1.5)));
        body.accept(player);
    }

    private static void leave(ServerPlayer player) {
        player.level().getServer().getPlayerList().remove(player);
    }

    private static void hire(GameTestHelper helper, StoryNpcEntity npc, ServerPlayer player) {
        var result = StoryNpcsAccess.mod(npc).getApplicationService().hireFollower(
                FollowerStateMutationRequest.setOwner("player", player.getUUID(), player.getUUID(),
                        NamespacedId.of(npc.getDefinitionId()), player.getUUID(), UUID.randomUUID(), 0),
                npc.getFollowerRole(), npc.getCompanionProfile());
        helper.assertTrue(result.applied(), "hiring should work: " + result.diagnostics().getErrors());
    }

    private static PlayerProgressionActionRequest trip(ServerPlayer player) {
        return new PlayerProgressionActionRequest("transport.request", "player",
                player.getUUID(), player.getUUID(), UUID.randomUUID(), -1);
    }

    private static QuestObjective objective(String id, QuestObjective.Type type, String target, int count) {
        return new QuestObjective(id, type, target, count);
    }

    private static NamespacedId quest(GameTestHelper helper, StoryNpcs mod, String name,
                                      QuestObjective... objectives) {
        NamespacedId id = NamespacedId.of("storynpcs:test/play_" + name);
        Quest quest = new Quest(id, name);
        quest.setObjectives(List.of(objectives));
        var saved = mod.getApplicationService().saveQuest(quest);
        helper.assertFalse(saved.hasErrors(), "quest should save: " + saved.getErrors());
        return id;
    }

    private static void start(GameTestHelper helper, StoryNpcs mod, ServerPlayer player, NamespacedId quest) {
        var service = mod.getApplicationService();
        UUID id = player.getUUID();
        var result = service.mutateQuestProgression(QuestProgressionMutationRequest.start("system", null, id,
                quest, service.currentQuestProgressionRevision(id), UUID.randomUUID()));
        helper.assertTrue(result.applied(), "quest should start: " + result.diagnostics().getErrors());
    }

    private static QuestProgressState state(StoryNpcs mod, ServerPlayer player, NamespacedId quest) {
        return mod.getProgressionRepository().getOrCreate(player.getUUID()).getQuests().get(quest);
    }

    private static int count(StoryNpcs mod, ServerPlayer player, NamespacedId quest, String objective) {
        return state(mod, player, quest).getObjectiveCounts().getOrDefault(objective, 0);
    }

    private static boolean completed(StoryNpcs mod, ServerPlayer player, NamespacedId quest) {
        return state(mod, player, quest).getStatus() == QuestProgressState.Status.COMPLETED;
    }
}
