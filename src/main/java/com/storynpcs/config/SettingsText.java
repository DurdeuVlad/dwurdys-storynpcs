package com.storynpcs.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.electronwill.nightconfig.core.io.ParsingException;
import com.electronwill.nightconfig.core.io.ParsingMode;
import com.electronwill.nightconfig.core.utils.CommentedConfigWrapper;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.storynpcs.StoryNpcs;
import net.minecraftforge.common.ForgeConfigSpec;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.LinkedHashMap;

/**
 * The settings of one TOML file, for {@link SafeModConfig}. The settings in memory are complete at every
 * moment: a file is read and corrected on the side first. The file on the disk is complete at every moment too.
 * A file that cannot be read, or that is empty, never replaces settings that are in use.
 */
final class SettingsText extends CommentedConfigWrapper<CommentedConfig> implements CommentedFileConfig {

    /** How many looks in a row find an empty file before the settings in use are written to it again. */
    private static final int EMPTY_LOOKS = 3;
    private static final int BACKUPS = 5;

    private record Stamp(FileTime time, long size) {}

    private final Path path;
    private final ForgeConfigSpec spec;
    /** The file as it was last read or written here. */
    private @Nullable Stamp seen;
    /** The file at the last look, when it had changed. Whoever writes it may not be done yet. */
    private @Nullable Stamp pending;
    private int emptyLooks;
    /** The file as somebody left it cannot be read. It is copied before anything is written over it. */
    private boolean unreadable;
    private boolean changed;

    private SettingsText(Path path, ForgeConfigSpec spec) {
        super(empty());
        this.path = path;
        this.spec = spec;
    }

    /** @param fromPack used when there is no file yet, or an empty one */
    static SettingsText open(Path path, Path fromPack, ForgeConfigSpec spec) {
        var file = new SettingsText(path, spec);
        CommentedConfig found = null;
        try {
            found = read(path);
        } catch (ParsingException broken) {
            file.keepACopy(broken);
        }
        if (found == null || found.isEmpty()) {
            try {
                found = read(fromPack);
            } catch (ParsingException broken) {
                StoryNpcs.LOGGER.error("{} cannot be read and is ignored: {}", fromPack, broken.getMessage());
            }
        }
        file.take(found != null ? found : empty());
        file.save();
        file.changed = false;
        return file;
    }

    /** Keeps the order of the file. */
    private static CommentedConfig empty() { return CommentedConfig.of(LinkedHashMap::new, TomlFormat.instance()); }

    /** Null when there is no such file. */
    private static @Nullable CommentedConfig read(Path path) {
        try {
            if (!Files.exists(path)) return null;
            String text = Files.readString(path);
            // Some editors of Windows put this mark in front.
            CommentedConfig found = empty();
            TomlFormat.instance().createParser().parse(text.startsWith("\uFEFF") ? text.substring(1) : text, found,
                    ParsingMode.REPLACE);
            return found;
        } catch (IOException | RuntimeException unreadable) {
            // Also a file that is not saved as UTF-8.
            throw new ParsingException(unreadable.toString(), unreadable);
        }
    }

    /** Corrects what was read and puts it in the place of the settings in use, group by group. */
    private void take(CommentedConfig found) {
        spec.correct(found, (action, name, wrong, right) -> {
            if (wrong != null) {
                StoryNpcs.LOGGER.warn("{}: {} = {} is not possible, it is now {}", path.getFileName(),
                        String.join(".", name), wrong, right == null ? "removed" : right);
            }
        });
        putAll(found);
        putAllComments(found);
    }

    private @Nullable Stamp stamp() {
        try {
            return new Stamp(Files.getLastModifiedTime(path), Files.size(path));
        } catch (IOException missing) {
            return null;
        }
    }

    /** Once a second. Takes in an edit when the file has not changed since the last look. */
    void look() {
        Stamp now = stamp();
        if (now == null || now.equals(seen)) {
            emptyLooks = 0;
        } else if (now.equals(pending)) {
            takeEdit(now);
        }
        pending = now;
    }

    /** Takes in an edit without waiting. True when there was one. */
    boolean refresh() {
        Stamp now = stamp();
        return now != null && !now.equals(seen) && takeEdit(now);
    }

    private boolean takeEdit(Stamp now) {
        CommentedConfig edited;
        try {
            edited = read(path);
        } catch (ParsingException broken) {
            StoryNpcs.LOGGER.error("{} cannot be read, so the settings stay as they were: {}", path, broken.getMessage());
            seen = now; // said once
            unreadable = true;
            return false;
        }
        if (edited == null) return false;
        if (edited.isEmpty()) {
            if (++emptyLooks >= EMPTY_LOOKS) {
                StoryNpcs.LOGGER.warn("{} was empty. The settings in use are saved to it again.", path);
                save();
            }
            return false;
        }
        emptyLooks = 0;
        unreadable = false;
        seen = now;
        take(edited);
        spec.afterReload();
        save();
        changed = true;
        return true;
    }

    private void keepACopy(ParsingException broken) {
        StoryNpcs.LOGGER.error("{} cannot be read. It is kept beside it as a .bak file. {}", path, broken.getMessage());
        backUp();
    }

    /** Keeps the last few, named as Forge names them; number 1 is the newest. */
    private void backUp() {
        String name = path.getFileName().toString();
        String plain = name.substring(0, name.lastIndexOf('.'));
        try {
            for (int i = BACKUPS; i > 0; i--) {
                Path newer = i == 1 ? path : path.resolveSibling(plain + "-" + (i - 1) + ".toml.bak");
                if (Files.exists(newer)) {
                    Files.copy(newer, path.resolveSibling(plain + "-" + i + ".toml.bak"),
                            StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (IOException failure) {
            StoryNpcs.LOGGER.error("{} could not be copied", path, failure);
        }
    }

    boolean takeChanged() {
        boolean was = changed;
        changed = false;
        return was;
    }

    /** Writes the settings in use, in one step: somebody who reads the file finds the old or the new one. */
    @Override
    public void save() {
        String text = TomlFormat.instance().createWriter().writeToString(this);
        try {
            if (Files.exists(path) && Arrays.equals(Files.readAllBytes(path),
                    text.getBytes(StandardCharsets.UTF_8))) {
                seen = stamp();
                return;
            }
            if (unreadable) {
                unreadable = false;
                StoryNpcs.LOGGER.warn("{} still cannot be read. It is kept beside it as a .bak file.", path);
                backUp();
            }
            Files.createDirectories(path.getParent());
            Path target = Files.exists(path) ? path.toRealPath() : path;
            Path beside = target.resolveSibling(target.getFileName() + ".tmp");
            try {
                Files.writeString(beside, text);
                Files.move(beside, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException cannotReplace) {
                // For example a single file that a container mounts from outside.
                Files.writeString(target, text);
                Files.deleteIfExists(beside);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(path + " cannot be saved", failure);
        }
        seen = stamp();
        changed = true;
    }

    /** Reads the file again, as after an edit. */
    @Override
    public void load() { refresh(); }

    @Override
    public void close() {}

    @Override
    public File getFile() { return path.toFile(); }

    @Override
    public Path getNioPath() { return path; }
}
