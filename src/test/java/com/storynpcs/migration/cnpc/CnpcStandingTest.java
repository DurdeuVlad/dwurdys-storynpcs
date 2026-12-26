package com.storynpcs.migration.cnpc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.DeflaterOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Region files written here byte by byte, as the game lays them out. */
class CnpcStandingTest {

    @TempDir
    Path world;

    private static CompoundTag npc(String name, int number, double x, double z, String more) throws Exception {
        return TagParser.parseCompoundFully("{id:\"customnpcs:customnpc\",Name:\"" + name + "\",NpcJob:0,Health:" + number
                + ".0f,Pos:[" + x + "d,64.0d," + z + "d],Rotation:[90.0f,0.0f],UUID:[I;1,2,3," + number + "]" + more + "}");
    }

    private static CompoundTag chunk(CompoundTag... entities) {
        ListTag list = new ListTag();
        list.addAll(List.of(entities));
        CompoundTag chunk = new CompoundTag();
        chunk.put("Entities", list);
        return chunk;
    }

    private static byte[] packed(CompoundTag chunk) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(new DeflaterOutputStream(bytes))) {
            NbtIo.write(chunk, out);
        }
        return bytes.toByteArray();
    }

    /** One chunk per entry; an empty one stands for damaged bytes. */
    private void region(String folder, boolean external, CompoundTag... chunks) throws Exception {
        ByteBuffer file = ByteBuffer.allocate(4096 * (2 + 2 * chunks.length));
        Path directory = Files.createDirectories(world.resolve(folder));
        for (int i = 0; i < chunks.length; i++) {
            byte[] data = chunks[i].isEmpty() ? new byte[] {1, 2, 3} : packed(chunks[i]);
            int sector = 2 + 2 * i;
            file.putInt(i * 4, sector << 8 | 2);
            file.position(sector * 4096);
            if (external) {
                file.putInt(1).put((byte) (2 | 128));
                Files.write(directory.resolve("c." + (32 + i) + ".-32.mcc"), data);
            } else {
                file.putInt(data.length + 1).put((byte) 2).put(data);
            }
        }
        Files.write(directory.resolve("r.1.-1.mca"), file.array());
    }

    @Test
    @DisplayName("NPCs are found in every dimension, riding, beside a damaged chunk and in a file of their own")
    void found() throws Exception {
        CompoundTag boat = TagParser.parseCompoundFully("{id:\"minecraft:boat\"}");
        ListTag riders = new ListTag();
        riders.add(npc("Rider", 2, 5, 5, ""));
        boat.put("Passengers", riders);
        CompoundTag shot = TagParser.parseCompoundFully("{id:\"customnpcs:customnpcprojectile\",Pos:[1.0d,1.0d,1.0d]}");
        region("entities", false, chunk(npc("Guard", 1, 1, 1, ""), shot), new CompoundTag(), chunk(boat));
        region("DIM-1/entities", true, chunk(npc("Demon", 3, 9, 9, "")));
        region("dimensions/sky/isles/high/entities", false, chunk(npc("Angel", 4, 2, 2, "")));

        assertThat(CnpcStanding.read(world)).extracting(npc -> npc.dimension() + " " + npc.entity().getStringOr("Name", ""))
                .containsExactlyInAnyOrder("minecraft:overworld Guard", "minecraft:overworld Rider",
                        "minecraft:the_nether Demon", "sky:isles/high Angel");
    }

    @Test
    @DisplayName("Equal guards are one character, and one that wandered off goes back to its post")
    void characters() throws Exception {
        region("entities", false, chunk(npc("Guard", 1, 10.3, 1.5, ",StartPosNew:[I;10,64,1],Orientation:45"),
                npc("Guard", 2, 30, 30, ",StartPosNew:[I;20,64,1],Orientation:45"),
                npc("Guard", 3, 40.5, 1.5, ",Title:\"Captain\"")));
        Map<String, List<CnpcStanding>> all = CnpcStanding.byCharacter(CnpcStanding.read(world));

        assertThat(all).containsOnlyKeys("world/overworld 10 64 1", "world/overworld 40 64 1");
        List<CnpcStanding> guards = all.get("world/overworld 10 64 1");
        assertThat(guards).extracting(CnpcStanding::x).containsExactly(10.3, 20.5);
        assertThat(guards.getLast().z()).isEqualTo(1.5);
        assertThat(guards.getLast().yaw()).isEqualTo(45f);
        assertThat(all.get("world/overworld 40 64 1").getFirst().yaw()).isEqualTo(90f);
    }

    @Test
    @DisplayName("NPCs are kept before the game deletes them, and a mod that comes back is read again")
    void rescue() throws Exception {
        CnpcRescue rescue = new CnpcRescue(world);
        region("entities", false, chunk(npc("Guard", 1, 1, 1, "")));
        region("region", false, terrain(2, 517, -60, -510, "npcwaypoint", "LocationName:\"Mill\""));
        assertThat(rescue.beforeWorldLoads(false)).as("no CustomNPCs world").isEqualTo(kept(0, 0));
        Files.createDirectories(world.resolve("customnpcs"));

        assertThat(rescue.beforeWorldLoads(true)).as("mod still there").isEqualTo(kept(0, 0));
        assertThat(rescue.beforeWorldLoads(false)).isEqualTo(kept(1, 1));
        region("entities", false, chunk()); // what the game leaves of it
        region("region", false, new CompoundTag());
        assertThat(rescue.beforeWorldLoads(false)).isEqualTo(kept(1, 1));
        assertThat(rescue.all(false).npcs()).hasSize(1);
        assertThat(rescue.all(false).blocks()).extracting(CnpcBlock::block).containsExactly("npcwaypoint");

        rescue.beforeWorldLoads(true);
        region("entities", false, chunk(npc("Cook", 2, 1, 1, "")));
        assertThat(rescue.all(true).npcs()).hasSize(2);
        assertThat(rescue.all(true).blocks()).as("still in their places").isEmpty();
        assertThat(rescue.beforeWorldLoads(false)).isEqualTo(kept(2, 1));
    }

    private static CnpcRescue.Kept kept(int npcs, int blocks) { return new CnpcRescue.Kept(npcs, blocks); }

    /** A chunk with one block of the mod in a section that has this many kinds of blocks. */
    private static CompoundTag terrain(int kinds, int x, int y, int z, String block, String data) throws Exception {
        ListTag palette = new ListTag();
        for (int i = 0; i < kinds - 1; i++) palette.add(TagParser.parseCompoundFully("{Name:\"test:block_" + i + "\"}"));
        palette.add(TagParser.parseCompoundFully("{Name:\"customnpcs:" + block + "\",Properties:{rotation:\"3\"}}"));
        int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(kinds - 1));
        int perLong = 64 / bits;
        long[] packed = new long[(4096 + perLong - 1) / perLong];
        int index = ((y & 15) * 16 + (z & 15)) * 16 + (x & 15);
        packed[index / perLong] |= (long) (kinds - 1) << index % perLong * bits;
        CompoundTag states = new CompoundTag();
        states.put("palette", palette);
        states.putLongArray("data", packed);
        CompoundTag section = new CompoundTag();
        section.putByte("Y", (byte) (y >> 4));
        section.put("block_states", states);
        ListTag sections = new ListTag();
        sections.add(TagParser.parseCompoundFully("{Y:-1b,block_states:{palette:[{Name:\"minecraft:air\"}]}}"));
        sections.add(section);
        CompoundTag chunk = new CompoundTag();
        chunk.put("sections", sections);
        ListTag saved = new ListTag();
        saved.add(TagParser.parseCompoundFully("{id:\"minecraft:chest\",x:" + x + ",y:" + (y + 1) + ",z:" + z + "}"));
        saved.add(TagParser.parseCompoundFully("{id:\"customnpcs:tile\",x:" + x + ",y:" + y + ",z:" + z + "," + data + "}"));
        chunk.put("block_entities", saved);
        return chunk;
    }

    @Test
    @DisplayName("Placed blocks are found with their direction, however many kinds of blocks are around them")
    void blocks() throws Exception {
        region("region", false, terrain(2, 512, -60, -512, "npcmailbox", "a:1"),
                terrain(17, 543, 70, -497, "npcborder", "BorderHeight:4"));
        region("DIM1/region", false, terrain(300, 515, 200, -501, "npcscripted", "a:1"));

        List<CnpcBlock> found = CnpcBlock.read(world);
        assertThat(found).extracting(CnpcBlock::place).containsExactlyInAnyOrder("world/overworld 512 -60 -512",
                "world/overworld 543 70 -497", "world/the_end 515 200 -501");
        assertThat(found).extracting(CnpcBlock::block).containsExactlyInAnyOrder("npcmailbox", "npcborder", "npcscripted");
        assertThat(found).allMatch(block -> block.state().getStringOr("rotation", "").equals("3"));
        assertThat(CnpcBlock.load(TagParser.parseCompoundFully(found.getFirst().save().toString()))).isEqualTo(found.getFirst());
    }
}
