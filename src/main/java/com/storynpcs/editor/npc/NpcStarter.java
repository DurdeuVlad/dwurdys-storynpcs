package com.storynpcs.editor.npc;

import com.storynpcs.domain.boss.BossAim;
import com.storynpcs.domain.boss.BossAttack;
import com.storynpcs.domain.boss.BossAttackType;
import com.storynpcs.domain.boss.BossFight;
import com.storynpcs.domain.boss.BossLook;
import com.storynpcs.domain.boss.BossPhase;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.companion.CompanionProfile;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDisplay;
import com.storynpcs.domain.npc.NpcInventory;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.domain.npc.NpcMark;
import com.storynpcs.domain.npc.NpcVoice;
import com.storynpcs.domain.npc.TacticalStance;
import com.storynpcs.domain.role.smith.BlacksmithRole;
import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.domain.role.trader.TraderRole;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.integration.FarmersDelightKinds;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * NPCs that already work, to start from instead of an empty form. Each one is
 * an ordinary definition afterwards: every value can be changed in the editor.
 */
public enum NpcStarter {
    BLANK(FormSection.LOOK),
    VILLAGER(FormSection.TALK),
    SHOPKEEPER(FormSection.ROLE),
    /** Offered only where there are pots to cook in, see {@link #offered}. */
    INNKEEPER(FormSection.ROLE),
    BLACKSMITH(FormSection.ROLE),
    QUEST_GIVER(FormSection.TALK),
    GUARD(FormSection.FIGHT),
    ENEMY(FormSection.FIGHT),
    /** A finished fight with three phases, which needs nothing else. */
    BOSS(FormSection.BOSS),
    COMPANION(FormSection.ROLE);

    private static final NamespacedId GOBLINS = NamespacedId.of("storynpcs", "goblins");
    private static final NamespacedId TOWN_GUARD = NamespacedId.of("storynpcs", "town_guard");

    private final FormSection opensAt;

    NpcStarter(FormSection opensAt) { this.opensAt = opensAt; }

    /** What an author can start from on this server. */
    public static List<NpcStarter> offered(EditorCatalog catalog) {
        boolean cooks = !catalog.outside(FarmersDelightKinds.COOK.id()).isEmpty();
        return Arrays.stream(values()).filter(starter -> starter != INNKEEPER || cooks).toList();
    }

    /** Where the editor opens afterwards: the section an author will most likely change first. */
    public FormSection opensAt() { return opensAt; }

    public FormText label() { return FormText.of("starter." + wire()); }
    public FormText description() { return FormText.of("starter." + wire() + ".about"); }

    private String wire() { return name().toLowerCase(Locale.ROOT); }

    /**
     * Fills in a new NPC.
     *
     * @param texts turns a form text into the author's language, for the title and the lines
     * @param name a name for the NPC, or null to keep the one it has
     */
    public void applyTo(NpcDefinition npc, EditorCatalog catalog, Function<FormText, String> texts, String name) {
        if (this == BLANK) return;
        // Creates the parts of the definition that a hand-made one may lack.
        new NpcForm(npc, catalog);
        if (name != null && !name.isBlank()) npc.getDisplay().setName(name);
        npc.getDisplay().setTitle(texts.apply(FormText.of("starter." + wire() + ".title")));
        NpcAi ai = npc.getAi();
        NpcVoice voice = new NpcVoice();
        if (this != ENEMY && this != BOSS && this != COMPANION) {
            voice.setLinesFor(NpcVoice.Moment.INTERACT, List.of(line(texts, "interact")));
        }
        switch (this) {
            case VILLAGER -> {
                wander(ai, 8);
                ai.setTacticalStance(TacticalStance.PASSIVE);
                ai.setPanicOnHurt(true);
                voice.setLinesFor(NpcVoice.Moment.IDLE, List.of(line(texts, "idle")));
                voice.setSound(NpcVoice.Cue.HURT, "minecraft:entity.villager.hurt");
                voice.setSound(NpcVoice.Cue.DEATH, "minecraft:entity.villager.death");
            }
            case SHOPKEEPER -> {
                skin(npc, "merchant");
                ai.setTacticalStance(TacticalStance.PASSIVE);
                TraderRole shop = new TraderRole();
                shop.addListing(new TradeListing("minecraft:bread", 6, "minecraft:emerald", 1));
                shop.addListing(new TradeListing("minecraft:emerald", 1, "minecraft:wheat", 20));
                npc.setTrader(shop);
            }
            case INNKEEPER -> {
                skin(npc, "merchant");
                ai.setTacticalStance(TacticalStance.PASSIVE);
                TraderRole inn = new TraderRole();
                for (String meal : List.of("vegetable_soup", "beef_stew", "hot_cocoa")) {
                    TradeListing offer = new TradeListing("farmersdelight:" + meal, 1, "minecraft:emerald", 1);
                    offer.setMaxUses(8);
                    inn.addListing(offer);
                }
                npc.setTrader(inn);
                JobConfig cook = new JobConfig(JobType.COOK);
                cook.setCookForShop(true);
                npc.setJob(cook);
            }
            case BLACKSMITH -> {
                skin(npc, "merchant");
                ai.setTacticalStance(TacticalStance.PASSIVE);
                npc.setBlacksmith(new BlacksmithRole());
                equip(npc, NpcInventory.ItemSlot.RIGHT_HAND, "mace");
            }
            case QUEST_GIVER -> {
                ai.setTacticalStance(TacticalStance.PASSIVE);
                npc.setMarks(List.of(new NpcMark(1, 0xFFFF00, "")));
            }
            case GUARD -> {
                skin(npc, "captain");
                wander(ai, 12);
                ai.setTacticalStance(TacticalStance.GUARD);
                npc.setJob(new JobConfig(JobType.GUARD));
                if (catalog.has(FormField.Source.FACTION, TOWN_GUARD.toString())) npc.setFactionId(TOWN_GUARD);
                npc.getStats().setMaxHealth(40);
                npc.getStats().setAttackDamage(6);
                equip(npc, NpcInventory.ItemSlot.RIGHT_HAND, "iron_sword");
                equip(npc, NpcInventory.ItemSlot.LEFT_HAND, "shield");
                voice.setLinesFor(NpcVoice.Moment.ATTACK, List.of(line(texts, "attack")));
            }
            case ENEMY -> {
                skin(npc, "goblin");
                npc.getDisplay().setModelSize(4);
                wander(ai, 8);
                ai.setTacticalStance(TacticalStance.AGGRESSIVE);
                ai.setAttackOnSight(true);
                if (catalog.has(FormField.Source.FACTION, GOBLINS.toString())) npc.setFactionId(GOBLINS);
                npc.getStats().setAttackDamage(3);
                npc.getStats().setXpReward(5);
                equip(npc, NpcInventory.ItemSlot.RIGHT_HAND, "stone_sword");
                npc.getInventory().setDrop(0, NpcItemStack.single(NamespacedId.of("minecraft", "gold_nugget")), 50);
                voice.setLinesFor(NpcVoice.Moment.ATTACK, List.of(line(texts, "attack")));
            }
            case BOSS -> {
                skin(npc, "mercenary");
                npc.getDisplay().setModelSize(6);
                npc.getDisplay().setBossBarMode(2);
                ai.setTacticalStance(TacticalStance.AGGRESSIVE);
                ai.setReturnToStart(true);
                npc.getStats().setMaxHealth(300);
                // The sword adds 5. The attacks with a mark have to hurt more than plain blows.
                npc.getStats().setAttackDamage(1);
                npc.getStats().setXpReward(100);
                equip(npc, NpcInventory.ItemSlot.RIGHT_HAND, "iron_sword");
                npc.getInventory().setLootFor(NpcInventory.LootFor.FIGHTERS);
                npc.getInventory().setDrop(0, new NpcItemStack(NamespacedId.of("minecraft", "emerald"), 8, ""), 100);
                npc.getInventory().setDrop(1, NpcItemStack.single(NamespacedId.of("minecraft", "diamond")), 50);
                voice.setLinesFor(NpcVoice.Moment.ATTACK, List.of(line(texts, "attack")));
                npc.setBoss(banditChief(texts));
            }
            case COMPANION -> {
                skin(npc, "mercenary");
                ai.setTacticalStance(TacticalStance.DEFENSIVE);
                ai.setDefendOwner(true);
                CompanionProfile hire = new CompanionProfile();
                hire.setWageAmount(2);
                npc.setCompanion(hire);
                npc.getStats().setMaxHealth(40);
                npc.getStats().setAttackDamage(6);
                equip(npc, NpcInventory.ItemSlot.RIGHT_HAND, "iron_sword");
                voice.setLinesFor(NpcVoice.Moment.IDLE, List.of(line(texts, "idle")));
                voice.setLinesFor(NpcVoice.Moment.ATTACK, List.of(line(texts, "attack")));
            }
            default -> throw new IllegalStateException("no content for starter " + this);
        }
        npc.setVoice(voice);
    }

    /** Each phase adds one thing to learn: first the marks, then helpers and a shield, then all of it faster. */
    private BossFight banditChief(Function<FormText, String> texts) {
        BossFight boss = new BossFight();
        boss.setArenaRadius(24);
        boss.setStartRadius(10);
        boss.setStartLine(line(texts, "start"));
        boss.setResetLine(line(texts, "reset"));
        BossAttack slam = new BossAttack(BossAttackType.CIRCLE);
        slam.setDamage(10.0);
        boss.setAttacks(List.of(slam));

        BossPhase alone = new BossPhase();
        alone.setName(texts.apply(FormText.of("starter.boss.phase_first")));
        alone.setAttacks(List.of(chargeTheFarthest()));

        BossPhase withHelp = new BossPhase();
        withHelp.setName(texts.apply(FormText.of("starter.boss.phase_second")));
        withHelp.setBelowHealthPercent(65);
        withHelp.setLine(line(texts, "second"));
        withHelp.setHelper("minecraft:pillager");
        BossAttack shield = new BossAttack(BossAttackType.SHIELD);
        shield.setWhileHelpersLive(true);
        withHelp.setAttacks(List.of(new BossAttack(BossAttackType.CONE), shield));

        BossPhase furious = new BossPhase();
        furious.setName(texts.apply(FormText.of("starter.boss.phase_third")));
        furious.setBelowHealthPercent(30);
        furious.setLine(line(texts, "third"));
        furious.setDamagePercent(120);
        furious.setPauseTicks(20);
        BossLook look = new BossLook();
        look.setModelSize(8);
        look.setTint(0xFF9080);
        look.setBossBarColor(NpcDisplay.BossBarColor.RED);
        look.setMovementSpeed(0.32);
        look.getEquipment().put(NpcInventory.ItemSlot.RIGHT_HAND,
                NpcItemStack.single(NamespacedId.of("minecraft", "netherite_sword")));
        furious.setLook(look);
        furious.setAttacks(List.of(new BossAttack(BossAttackType.ROCKS), chargeTheFarthest(), new BossAttack(BossAttackType.CONE)));

        boss.setPhases(List.of(alone, withHelp, furious));
        return boss;
    }

    /** So that nobody is safe just by standing far away. */
    private static BossAttack chargeTheFarthest() {
        BossAttack charge = new BossAttack(BossAttackType.CHARGE);
        charge.setAim(BossAim.FARTHEST);
        return charge;
    }

    private String line(Function<FormText, String> texts, String moment) {
        return texts.apply(FormText.of("starter." + wire() + ".line_" + moment));
    }

    private static void wander(NpcAi ai, int range) {
        ai.setMovementType(NpcAi.MovementType.WANDERING);
        ai.setWalkingRange(range);
    }

    private static void skin(NpcDefinition npc, String file) {
        npc.getDisplay().setSkinTexture("storynpcs:textures/entity/" + file + ".png");
    }

    private static void equip(NpcDefinition npc, NpcInventory.ItemSlot slot, String item) {
        npc.getInventory().equip(slot, NpcItemStack.single(NamespacedId.of("minecraft", item)));
    }
}
