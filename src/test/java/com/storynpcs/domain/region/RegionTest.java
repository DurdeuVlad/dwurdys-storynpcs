package com.storynpcs.domain.region;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.level.LevelRange;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RegionTest {

    private static final String WORLD = "minecraft:overworld";

    private static Region region(String id, int size) {
        Region region = new Region(NamespacedId.of("storynpcs", id), id);
        region.setAreas(List.of(new RegionArea(size, 0, size, -size, 100, -size)));
        return region;
    }

    private static List<String> at(RegionIndex index, int x, int y, int z) {
        return index.at(WORLD, x, y, z).stream().map(Region::getName).toList();
    }

    @Test
    @DisplayName("Any two opposite corners make the area, and both belong to it")
    void corners() {
        RegionArea area = new RegionArea(5, 70, -3, -5, 60, 3);
        assertThat(area.contains(-5, 60, -3)).isTrue();
        assertThat(area.contains(5, 70, 3)).isTrue();
        assertThat(area.contains(6, 65, 0)).isFalse();
        assertThat(area.volume()).isEqualTo(11 * 11 * 7);
        assertThatThrownBy(() -> new RegionArea(0, 0, 0, 40_000_000, 0, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Of regions that overlap the smaller decides, unless one has a higher priority")
    void order() {
        Region forest = region("forest", 100);
        Region village = region("village", 20);
        RegionIndex index = new RegionIndex(List.of(forest, village));
        assertThat(at(index, 0, 50, 0)).containsExactly("village", "forest");
        assertThat(at(index, 50, 50, 0)).containsExactly("forest");
        assertThat(at(index, 0, 101, 0)).isEmpty();
        assertThat(index.at("minecraft:the_nether", 0, 50, 0)).isEmpty();
        forest.setPriority(1);
        assertThat(at(new RegionIndex(List.of(forest, village)), 0, 50, 0)).containsExactly("forest", "village");
        village.setEnabled(false);
        assertThat(at(new RegionIndex(List.of(forest, village)), 0, 50, 0)).containsExactly("forest");
    }

    @Test
    @DisplayName("A region without a word about levels or a rule leaves it to the one around it")
    void aroundIt() {
        Region forest = region("forest", 100);
        forest.setMinLevel(5);
        forest.setMaxLevel(10);
        forest.setRule(RegionRule.BUILD, RegionRule.Decision.DENY);
        Region camp = region("camp", 20);
        camp.setRule(RegionRule.PVP, RegionRule.Decision.DENY);
        List<Region> here = new RegionIndex(List.of(forest, camp)).at(WORLD, 0, 50, 0);
        assertThat(RegionIndex.levels(here)).contains(new LevelRange(5, 10));
        assertThat(RegionIndex.deciding(here, RegionRule.BUILD)).contains(forest);
        camp.setRule(RegionRule.BUILD, RegionRule.Decision.ALLOW);
        assertThat(RegionIndex.deciding(here, RegionRule.BUILD)).contains(camp);
        assertThat(RegionIndex.deciding(here, RegionRule.MONSTERS)).isEmpty();
    }

    @Test
    @DisplayName("Finds the right regions on both sides of every chunk border, also at negative places")
    void chunks() {
        RegionIndex index = new RegionIndex(List.of(region("small", 17)));
        for (int x = -40; x <= 40; x++) {
            assertThat(at(index, x, 50, -x)).hasSize(Math.abs(x) <= 17 ? 1 : 0);
        }
    }

    @Test
    @DisplayName("One number is one level")
    void levels() {
        Region region = region("one", 1);
        assertThat(region.getLevels()).isEmpty();
        region.setMinLevel(7);
        assertThat(region.getLevels()).contains(new LevelRange(7, 7));
        region.setMinLevel(0);
        region.setMaxLevel(9);
        assertThat(region.getLevels()).contains(new LevelRange(9, 9));
    }

    @Test
    @DisplayName("Reads a file and refuses one without a place, a name or with reversed levels")
    void files() {
        DefinitionRegistry registry = new DefinitionRegistry();
        YamlDefinitionLoader loader = new YamlDefinitionLoader(registry);
        ValidationResult result = ValidationResult.valid();
        Region wood = loader.loadRegion("""
                id: storynpcs:dark_wood
                schemaVersion: 1
                name: Dark Wood
                minLevel: 10
                maxLevel: 15
                areas:
                  - {x1: 0, y1: -64, z1: 0, x2: 100, y2: 319, z2: 100}
                rules:
                  build: deny
                  PVP: ALLOW
                """, "regions/dark_wood.yaml", result);
        assertThat(result.getErrors()).isEmpty();
        assertThat(wood.decision(RegionRule.BUILD)).contains(RegionRule.Decision.DENY);
        assertThat(wood.decision(RegionRule.PVP)).contains(RegionRule.Decision.ALLOW);
        assertThat(registry.getRegion(wood.getId())).contains(wood);

        Stream.of("name: Nowhere\n", "wholeDimension: true\n", "name: A\nwholeDimension: true\nminLevel: 9\nmaxLevel: 3\n",
                "name: A\nareas: [{x1: 1, y1: 2, z1: 3}]\n", "name: A\nwholeDimension: true\nenterLevel: 5000\n").forEach(broken -> {
            ValidationResult problems = ValidationResult.valid();
            loader.loadRegion("id: storynpcs:broken\nschemaVersion: 1\n" + broken, "regions/broken.yaml", problems);
            assertThat(problems.hasErrors()).as(broken).isTrue();
            assertThat(registry.getRegion(NamespacedId.of("storynpcs:broken"))).as(broken).isEmpty();
        });
    }
}
