package com.storynpcs.domain.site;

import com.storynpcs.domain.common.DiagnosticError;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.region.RegionArea;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SiteTest {

    private static Site mill(Look... looks) {
        Site site = new Site(NamespacedId.of("storynpcs:mill"), "Mill", NamespacedId.of("minecraft:overworld"),
                new RegionArea(9, 9, 9, 0, 0, 0));
        site.setLooks(List.of(looks));
        return site;
    }

    private static List<String> problems(Site site) {
        return site.validate().getDiagnostics().stream().map(DiagnosticError::code).toList();
    }

    @Test
    @DisplayName("The two corners can be named in any order, and both belong to the place")
    void corners() {
        assertThat(mill().blocks()).isEqualTo(1000);
        assertThat(problems(mill())).isEmpty();
    }

    @Test
    @DisplayName("The words world and auto have a meaning of their own")
    void words() {
        assertThat(Look.isKey("rebuilt_2")).isTrue();
        for (String bad : new String[] {"world", "auto", "", "Ruins", "a/b", "..", "x".repeat(33), null}) assertThat(Look.isKey(bad)).as(bad).isFalse();
        assertThat(problems(mill(new Look("world", "")))).containsExactly("SITE_BAD_LOOK_KEY");
        assertThat(problems(mill(new Look("a", ""), new Look("a", "")))).containsExactly("SITE_LOOK_TWICE");
        Site site = mill(new Look("ruins", "The ruins"));
        assertThat(site.knows("ruins") && site.knows("world")).isTrue();
        assertThat(site.knows("rebuilt")).isFalse();
        assertThat(site.shownName("ruins")).isEqualTo("The ruins");
        assertThat(site.shownName("world")).isEqualTo("world");
    }

    @Test
    @DisplayName("Too many blocks, no name and no area are refused")
    void refused() {
        Site large = mill();
        large.setArea(new RegionArea(0, 0, 0, 511, 300, 511));
        assertThat(problems(large)).containsExactly("SITE_TOO_LARGE");
        large.setArea(new RegionArea(0, 0, 0, 512, 0, 0));
        assertThat(problems(large)).as("longer than a schematic can be").containsExactly("SITE_TOO_LARGE");
        assertThat(problems(new Site())).contains("SITE_NAME_MISSING", "SITE_AREA_MISSING");
        assertThatThrownBy(() -> mill(java.util.Collections.nCopies(Site.MAX_LOOKS + 1, new Look("a", "")).toArray(Look[]::new)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("What a player sees cannot depend on what a player sees")
    void noCircles() {
        Look look = new Look("ruins", "");
        look.setConditions(List.of(new DialogueCondition(DialogueCondition.Type.SITE_LOOK, "storynpcs:mill", "==", "world")));
        assertThat(problems(mill(look))).containsExactly("SITE_BAD_CONDITION");
    }

    @Test
    @DisplayName("A copy no longer changes with the original")
    void copy() {
        Site site = mill(new Look("ruins", ""));
        Site copy = SiteSerde.copy(site);
        site.getLooks().getFirst().setKey("other");
        assertThat(copy.look("ruins")).isPresent();
        assertThat(copy.getArea()).isEqualTo(site.getArea());
        assertThat(copy.isFade()).isTrue();
    }
}
