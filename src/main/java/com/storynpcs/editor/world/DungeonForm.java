package com.storynpcs.editor.world;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.dungeon.DungeonDifficulty;
import com.storynpcs.domain.dungeon.DungeonPerson;
import com.storynpcs.domain.dungeon.DungeonRoom;
import com.storynpcs.domain.dungeon.DungeonRoom.Goal;
import com.storynpcs.domain.dungeon.DungeonSpot;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.region.RegionRule;
import com.storynpcs.domain.board.BoardReset;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventSquad;
import com.storynpcs.domain.worldevent.WorldEvent;
import com.storynpcs.dungeon.DungeonLand;
import com.storynpcs.dungeon.Workshop;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.FormException;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.form.RowBuilder;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A dungeon: who may go in, its rooms one after the other, how hard it can be, and what is in the chest.
 * Its places are taken from where the author stands in its building.
 */
public final class DungeonForm extends LinesForm<Dungeon> {

    private static final String ID = "world.dungeon.";
    private static final String USUAL = "DEFAULT";
    /** What a new room reaches to each side of the author. */
    private static final int REACH = 6;

    private final Whereabouts here;

    public DungeonForm(String json, EditorCatalog catalog, Whereabouts here) {
        super(Dungeon.class, json, new Dungeon(), catalog);
        this.here = here;
        if (json.isEmpty()) {
            // The server makes the building that these places belong to.
            Workshop.startSmall(definition);
            definition.setDifficulties(List.of(new DungeonDifficulty("normal", "Normal")));
        }
    }

    // ---- places ----

    private Spot spotHere() {
        Spot spot = here.now();
        if (!isInBuilding(spot.dimension())) throw new FormException(FormText.of(ID + "error.not_in_building"));
        BlockPos corner = DungeonLand.cornerNear(spot.x(), spot.z());
        return new Spot(spot.dimension(), spot.x() - corner.getX(), spot.y(), spot.z() - corner.getZ(), spot.yaw());
    }

    private static boolean isInBuilding(String dimension) {
        return dimension.equals(DungeonLand.NIGHT.identifier().toString()) || dimension.equals(DungeonLand.DAY.identifier().toString());
    }

    @Override
    protected EventPoint pointHere() {
        Spot spot = spotHere();
        return new EventPoint(spot.x(), spot.y(), spot.z());
    }

    /** The block that the author looks at. */
    private EventPoint blockAhead() {
        String[] parts = here.block().split("[@,]");
        if (parts.length != 4 || !isInBuilding(parts[0])) throw new FormException(FormText.of(ID + "error.no_block"));
        int x = Integer.parseInt(parts[1]), z = Integer.parseInt(parts[3]);
        BlockPos corner = DungeonLand.cornerNear(x, z);
        return new EventPoint(x - corner.getX(), Integer.parseInt(parts[2]), z - corner.getZ());
    }

    @Override
    public String title() { return definition.getName(); }

    // ---- what is still missing ----

    @Override
    protected FormText missing() {
        for (int i = 0; i < definition.getRooms().size(); i++) {
            DungeonRoom room = definition.getRooms().get(i);
            if (room.problem() == null) continue;
            return FormText.of(ID + (room.getEnemies().stream().anyMatch(squad -> squad.getId() == null) ? "error.enemies"
                    : "error." + RowBuilder.lower(room.getGoal())), i + 1);
        }
        if (definition.getDifficulties().isEmpty()) return FormText.of(ID + "error.no_difficulty");
        if (definition.getDifficulties().stream().map(DungeonDifficulty::getKey).distinct().count()
                < definition.getDifficulties().size()) return FormText.of(ID + "error.same_key");
        if (definition.getMinPlayers() > definition.getMaxPlayers()) return FormText.of(ID + "error.players");
        List<List<QuestReward>> rewards = new ArrayList<>(List.of(definition.getRewards(), definition.getRandomRewards()));
        definition.getDifficulties().forEach(one -> rewards.add(one.getRewards()));
        return rewards.stream().anyMatch(this::isUnfinished) ? FormText.of("world.error.reward") : null;
    }

    @Override
    protected List<FormField> rows() { return new DungeonRows().build(); }

    private final class DungeonRows extends LineRows {

        List<FormField> build() {
            text(ID + "name", Dungeon.MAX_NAME, definition::getName, value -> definition.setName(value.trim())).required();
            hinted(text(ID + "about", Dungeon.MAX_TEXT, definition::getAbout, definition::setAbout));
            entering();
            building();
            rooms();
            difficulties();
            chest();
            advanced = true;
            moment(ID + "started", definition.getStarted(), true, false);
            moment(ID + "won", definition.getWon(), true, false);
            moment(ID + "lost", definition.getLost(), true, false);
            more();
            return rows();
        }

        // ---- who may go in ----

        private void entering() {
            header(ID + "header.entering");
            hinted(whole(ID + "min_players", 1, Dungeon.MAX_PLAYERS, definition::getMinPlayers, definition::setMinPlayers));
            hinted(whole(ID + "max_players", 1, Dungeon.MAX_PLAYERS, definition::getMaxPlayers, definition::setMaxPlayers));
            hinted(whole(ID + "price", 0, Dungeon.MAX_PRICE, definition::getPrice, definition::setPrice));
            if (definition.getPrice() > 0) item(ID + "price_item", definition::getPriceItem, definition::setPriceItem).required();
            hinted(whole(ID + "copies", 0, Dungeon.MAX_COPIES, definition::getMaxCopies, definition::setMaxCopies));
            hinted(toggle(ID + "in_random", definition::isInRandom, definition::setInRandom));
            advanced = true;
            conditions(ID + "condition", definition.getConditions(), Dungeon.MAX_CONDITIONS, definition::setConditions);
            advanced = false;
        }

        // ---- the building ----

        private void building() {
            hinted(header(ID + "header.building"));
            named(spot(ID + "arrival", definition::getArrival, definition::setArrival), ID + "arrival").required();
            hinted(choice(ID + "sky", "dungeon_sky", Dungeon.Sky.values(), definition::getSky, definition::setSky));
            hinted(pick(ID + "music", Source.SOUND, definition::getMusic, definition::setMusic));
            people();
        }

        /** NPCs who stand in the building. Saving the building adds and removes them. */
        private void people() {
            List<DungeonPerson> people = definition.getPeople();
            for (int i = 0; i < people.size(); i++) {
                String id = ID + "person." + i;
                DungeonPerson person = people.get(i);
                add(id, Kind.ENTRY).label(FormText.of(ID + "person.line", FormText.literal(known(Source.SPAWNABLE, text(person.getNpc()))),
                                (int) person.getAt().x(), (int) person.getAt().y(), (int) person.getAt().z()))
                        .hint(FormText.of(ID + "person.hint")).bind(() -> String.valueOf(isOpen(person)), value -> { })
                        .run(() -> openOnly(person));
                if (!isOpen(person)) continue;
                named(choice(id + ".counts", "dungeon_counts", DungeonPerson.Counts.values(), person::getCounts, person::setCounts),
                        ID + "person.counts");
                named(whole(id + ".from", 1, Dungeon.MAX_DIFFICULTIES, person::getFromDifficulty, person::setFromDifficulty),
                        ID + "person.from");
            }
        }

        // ---- rooms ----

        private void rooms() {
            hinted(header(ID + "header.rooms"));
            List<DungeonRoom> rooms = definition.getRooms();
            if (rooms.isEmpty()) note(ID + "no_room");
            for (int i = 0; i < rooms.size(); i++) {
                String id = ID + "room." + i;
                int at = i;
                DungeonRoom room = rooms.get(i);
                entry(id, room, roomLine(room, i + 1), () -> {
                    definition.setRooms(without(rooms, at));
                    forget(ID + "room.");
                });
                if (isOpen(room)) room(id, room, at);
            }
            if (rooms.size() < Dungeon.MAX_ROOMS) {
                hinted(add(ID + "room.add", Kind.ACTION)).run(() -> {
                    DungeonRoom added = new DungeonRoom();
                    Spot spot = here.now();
                    if (isInBuilding(spot.dimension())) added.setArea(aroundHere());
                    added.setEnemies(List.of(new EventSquad(NamespacedId.of("minecraft:zombie"), 4)));
                    definition.setRooms(with(rooms, added));
                    openOnly(added);
                });
            }
        }

        private RegionArea aroundHere() {
            Spot spot = spotHere();
            return AreaCorners.around((int) Math.floor(spot.x()), (int) Math.floor(spot.z()), REACH);
        }

        private FormText roomLine(DungeonRoom room, int number) {
            Object what = room.getName().isBlank() ? FormText.of("option.dungeon_goal." + lower(room.getGoal()))
                    : FormText.literal(room.getName());
            int enemies = room.getEnemies().stream().mapToInt(EventSquad::getCount).sum();
            return enemies == 0 ? FormText.of(ID + "room.line", number, what)
                    : FormText.of(ID + "room.line.enemies", number, what, enemies);
        }

        private void room(String id, DungeonRoom room, int at) {
            named(choice(id + ".goal", "dungeon_goal", Goal.values(), room::getGoal, goal -> {
                room.setGoal(goal);
                forget(id + ".");
            }).listed(), ID + "room.goal");
            named(text(id + ".name", Dungeon.MAX_NAME, room::getName, value -> room.setName(value.trim())), ID + "room.name");
            switch (room.getGoal()) {
                case SURVIVE, HOLD -> named(whole(id + ".seconds", 1, DungeonRoom.MAX_SECONDS, room::getSeconds, room::setSeconds),
                        ID + "room.seconds").unit("seconds");
                case USE -> {
                    named(point(id + ".block", room::getBlock, room::setBlock), ID + "room.block").required()
                            .side(FormText.of("step.this_block"), FormText.of("step.this_block.hint"), () -> {
                                room.setBlock(blockAhead());
                                forget(id + ".block");
                            });
                    named(item(id + ".item", room::getItem, room::setItem), ID + "room.item");
                    if (room.getItem() != null) {
                        titled(whole(id + ".item_count", 1, DungeonRoom.MAX_COUNT, room::getItemCount, room::setItemCount),
                                ID + "room.item_count");
                    }
                }
                case DEFEAT, REACH -> { }
            }
            area(id + ".area", room);
            squads(id + ".enemies", room.getEnemies(), room::setEnemies, false);
            named(spot(id + ".checkpoint", room::getCheckpoint, room::setCheckpoint), ID + "room.checkpoint");
            opens(id + ".opens", room);
            advanced = true;
            named(text(id + ".text", Dungeon.MAX_TEXT, room::getText, room::setText), ID + "room.text")
                    .whenEmpty(FormText.of("world.event.usual"));
            if (room.getArea() != null || room.getGoal() == Goal.USE) {
                named(toggle(id + ".show_place", room::isShowPlace, room::setShowPlace), ID + "room.show_place");
            }
            named(pick(id + ".scene", Source.SCENE, () -> text(room.getScene()), value -> room.setScene(id(value))), ID + "room.scene");
            if (at > 0) {
                named(add(id + ".earlier", Kind.ACTION), ID + "room.earlier").run(() -> {
                    List<DungeonRoom> changed = new ArrayList<>(definition.getRooms());
                    changed.add(at - 1, changed.remove(at));
                    definition.setRooms(changed);
                    forget(ID + "room.");
                });
            }
            advanced = false;
        }

        private void area(String id, DungeonRoom room) {
            if (room.getArea() == null) {
                named(add(id + ".add", Kind.ACTION), ID + "room.area.add").run(() -> room.setArea(aroundHere()));
                return;
            }
            Runnable remove = () -> {
                room.setArea(null);
                forget(id + ".");
            };
            corner(id + ".from", room::getArea, room::setArea, true, ID + "room.area.from", remove);
            corner(id + ".to", room::getArea, room::setArea, false, ID + "room.area.to", null);
            toggle(id + ".whole", () -> room.getArea().isWholeHeight(), on -> {
                if (on == room.getArea().isWholeHeight()) return;
                int floor = isInBuilding(here.now().dimension()) ? (int) Math.floor(here.now().y()) : DungeonLand.FLOOR + 1;
                room.setArea(AreaCorners.withHeight(room.getArea(), on, floor - 1, floor + REACH));
                forget(id + ".");
            }).label(FormText.of("world.region.whole_height")).hint(FormText.of("world.region.whole_height.hint"));
        }

        /** Boxes whose blocks go away. */
        private void opens(String id, DungeonRoom room) {
            List<RegionArea> boxes = room.getOpens();
            for (int i = 0; i < boxes.size(); i++) {
                int at = i;
                Consumer<RegionArea> set = box -> {
                    List<RegionArea> changed = new ArrayList<>(room.getOpens());
                    changed.set(at, box);
                    room.setOpens(changed);
                };
                Runnable remove = () -> {
                    room.setOpens(without(boxes, at));
                    forget(id + ".");
                };
                corner(id + "." + i + ".from", () -> room.getOpens().get(at), set, true, ID + "room.opens.from", remove);
                corner(id + "." + i + ".to", () -> room.getOpens().get(at), set, false, ID + "room.opens.to", null);
            }
            if (boxes.size() < DungeonRoom.MAX_OPENS) {
                named(add(id + ".add", Kind.ACTION), ID + "room.opens.add").run(() -> {
                    EventPoint block = blockAhead();
                    int x = (int) block.x(), y = (int) block.y(), z = (int) block.z();
                    room.setOpens(with(boxes, new RegionArea(x, y, z, x, y, z)));
                });
            }
        }

        private void corner(String id, Supplier<RegionArea> read, Consumer<RegionArea> write, boolean first, String label, Runnable remove) {
            FormField row = named(text(id, 64, () -> AreaCorners.written(read.get(), first), value -> write.accept(AreaCorners.moved(
                    read.get(), AreaCorners.read(value, read.get().isWholeHeight()), first))), label).required()
                    .side(FormText.of("world.here"), FormText.of("world.here.hint"), () -> set(id, read, write, first, pointHere()))
                    .side(FormText.of("step.this_block"), FormText.of("step.this_block.hint"), () -> set(id, read, write, first, blockAhead()));
            if (remove != null) row.remove(remove);
        }

        private void set(String id, Supplier<RegionArea> read, Consumer<RegionArea> write, boolean first, EventPoint at) {
            write.accept(AreaCorners.moved(read.get(), new int[] {(int) Math.floor(at.x()), (int) Math.floor(at.y()),
                    (int) Math.floor(at.z())}, first));
            forget(id);
        }

        // ---- difficulties ----

        private void difficulties() {
            hinted(header(ID + "header.difficulties"));
            List<DungeonDifficulty> all = definition.getDifficulties();
            for (int i = 0; i < all.size(); i++) {
                String id = ID + "difficulty." + i;
                int at = i;
                DungeonDifficulty one = all.get(i);
                entry(id, one, FormText.of(ID + "difficulty.line", FormText.literal(one.shownName()), one.getHealthPercent(),
                        one.getDamagePercent()), all.size() == 1 ? null : () -> {
                            definition.setDifficulties(without(all, at));
                            if (at == 0) definition.getDifficulties().getFirst().setAfterPrevious(false);
                            forget(ID + "difficulty.");
                        });
                if (isOpen(one)) difficulty(id, one, i);
            }
            if (all.size() < Dungeon.MAX_DIFFICULTIES) {
                hinted(add(ID + "difficulty.add", Kind.ACTION)).run(() -> {
                    DungeonDifficulty added = next(all.getLast());
                    definition.setDifficulties(with(all, added));
                    openOnly(added);
                });
            }
        }

        /** Half as strong again as the one before, and only open for those who have finished that. */
        private DungeonDifficulty next(DungeonDifficulty last) {
            int number = definition.getDifficulties().size() + 1;
            String key = definition.numberOf("hard") < 0 ? "hard" : "level_" + number;
            while (definition.numberOf(key) >= 0) key = "level_" + ++number;
            DungeonDifficulty added = new DungeonDifficulty(key, key.equals("hard") ? "Hard" : "Level " + number);
            added.setHealthPercent(Math.min(DungeonDifficulty.MAX_PERCENT, last.getHealthPercent() * 3 / 2));
            added.setDamagePercent(Math.min(DungeonDifficulty.MAX_PERCENT, last.getDamagePercent() * 5 / 4));
            added.setAfterPrevious(true);
            return added;
        }

        private void difficulty(String id, DungeonDifficulty one, int number) {
            titled(text(id + ".name", Dungeon.MAX_NAME, one::getName, value -> one.setName(value.trim())).required(),
                    ID + "difficulty.name");
            named(whole(id + ".health", 1, DungeonDifficulty.MAX_PERCENT, one::getHealthPercent, one::setHealthPercent),
                    ID + "difficulty.health").unit("percent");
            named(whole(id + ".damage", 0, DungeonDifficulty.MAX_PERCENT, one::getDamagePercent, one::setDamagePercent),
                    ID + "difficulty.damage").unit("percent");
            named(whole(id + ".count", 1, DungeonDifficulty.MAX_PERCENT, one::getCountPercent, one::setCountPercent),
                    ID + "difficulty.count").unit("percent");
            named(whole(id + ".level", 0, DungeonDifficulty.MAX_LEVEL, one::getLevel, one::setLevel), ID + "difficulty.level");
            named(whole(id + ".minutes", 0, 1440, one::getMinutes, one::setMinutes), ID + "difficulty.minutes").unit("minutes");
            named(whole(id + ".lives", 0, 1000, one::getLives, one::setLives), ID + "difficulty.lives");
            if (number > 0) {
                named(toggle(id + ".after", one::isAfterPrevious, one::setAfterPrevious), ID + "difficulty.after");
            }
            rewards(id + ".rewards", ID + "difficulty.rewards", one.getRewards(), Dungeon.MAX_REWARDS, one::setRewards);
            advanced = true;
            named(text(id + ".key", 32, one::getKey, value -> {
                if (!value.matches(DungeonDifficulty.KEY)) throw new FormException(FormText.of(ID + "error.key"));
                one.setKey(value);
            }).required(), ID + "difficulty.key");
            conditions(id + ".condition", one.getConditions(), Dungeon.MAX_CONDITIONS, one::setConditions);
            advanced = false;
        }

        // ---- rewards ----

        private void chest() {
            hinted(header(ID + "header.chest"));
            named(spot(ID + "chest", definition::getChest, definition::setChest), ID + "chest");
            rewards(ID + "rewards", definition.getRewards(), Dungeon.MAX_REWARDS, definition::setRewards);
            hinted(whole(ID + "chests", 0, Dungeon.MAX_CHESTS, definition::getChests, definition::setChests));
            if (definition.getChests() > 0) {
                hinted(choice(ID + "reset", "dungeon_reset", new BoardReset[] {BoardReset.DAILY, BoardReset.WEEKLY},
                        definition::getReset, definition::setReset));
                hinted(toggle(ID + "without_chests", definition::isPlayWithoutChests, definition::setPlayWithoutChests));
            }
            if (definition.isInRandom()) {
                rewards(ID + "random_rewards", definition.getRandomRewards(), Dungeon.MAX_REWARDS, definition::setRandomRewards);
            }
        }

        // ---- the rest ----

        private void more() {
            header("world.event.header.strength");
            var growth = definition.getGrowth();
            shared(whole(ID + "grow.count", 0, 1000, growth::getCountPercent, growth::setCountPercent), "grow.count").unit("percent");
            shared(whole(ID + "grow.health", 0, 1000, growth::getHealthPercent, growth::setHealthPercent), "grow.health").unit("percent");
            shared(whole(ID + "grow.damage", 0, 1000, growth::getDamagePercent, growth::setDamagePercent), "grow.damage").unit("percent");
            shared(whole(ID + "grow.players", 1, 100, growth::getMaxPlayers, growth::setMaxPlayers), "grow.players");
            hinted(header(ID + "header.rules"));
            for (RegionRule rule : RegionRule.values()) {
                choice(ID + "rule." + rule.key(), List.of(USUAL, "ALLOW", "DENY"), "dungeon_rule",
                        () -> definition.getRules().containsKey(rule) ? definition.getRules().get(rule).name() : USUAL, value -> {
                            if (value.equals(USUAL)) definition.getRules().remove(rule);
                            else definition.getRules().put(rule, RegionRule.Decision.valueOf(value));
                        }).label(FormText.of("world.region.rule." + rule.key())).hint(FormText.of("world.region.rule." + rule.key() + ".hint"));
            }
            header("world.event.header.more");
            hinted(toggle(ID + "enabled", definition::isEnabled, definition::setEnabled));
            titled(choice(ID + "color", "event_color", WorldEvent.Color.values(), definition::getColor, definition::setColor),
                    "world.event.color");
        }

        private FormField shared(FormField row, String text) { return named(row, "world.event." + text); }

        // ---- kinds of rows ----

        /** Three numbers and a button that takes the place, and the way to look, of the author. */
        private FormField spot(String id, Supplier<DungeonSpot> read, Consumer<DungeonSpot> write) {
            return text(id, 64, () -> read.get() == null ? "" : plain(read.get().x()) + " " + plain(read.get().y()) + " "
                    + plain(read.get().z()), value -> {
                if (value.isBlank()) {
                    write.accept(null);
                    return;
                }
                Spot spot = parsePlace(value, null);
                write.accept(new DungeonSpot(spot.x(), spot.y(), spot.z(), read.get() == null ? 0 : read.get().yaw()));
            }).side(FormText.of("world.here"), FormText.of("world.here.hint"), () -> {
                Spot spot = spotHere();
                write.accept(new DungeonSpot(spot.x(), spot.y(), spot.z(), spot.yaw()));
                forget(id);
            });
        }
    }
}
