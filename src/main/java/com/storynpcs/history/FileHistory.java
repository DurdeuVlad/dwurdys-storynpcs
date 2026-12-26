package com.storynpcs.history;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.IntSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The earlier versions of the files that a world is made of, so that a bad edit can be undone.
 * Every version is a plain copy, for example
 * {@code storynpcs/history/npcs/miller.yaml/000012_2026-12-26T15-59-00.123Z_saved_Vlad.yaml}: it can
 * be opened, and copied back by hand when the server does not start.
 *
 * <p>A file that cannot be copied is reported in the log and never keeps an edit from being saved.
 */
public final class FileHistory {

    private static final Logger LOGGER = LoggerFactory.getLogger(FileHistory.class);

    /** How many versions there are to go back to, beside the one in use, unless the server is set otherwise. */
    public static final int KEEP = 20;
    /** Stands in for a name in {@link #by} when the mod changes a file that it made for itself. */
    public static final String THE_MOD = "(mod)";
    /** Files that are gone keep their versions until this many others were deleted after them. */
    static final int KEEP_DELETED = 500;
    /** However many they are: a whole folder may have gone by mistake. */
    static final Duration KEEP_DELETED_FOR = Duration.ofDays(90);

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH-mm-ss.SSS'Z'", Locale.ROOT).withZone(ZoneOffset.UTC);
    private static final Pattern NAME = Pattern.compile("(\\d{6,9})_([^_]+)_([a-z-]+)_([A-Za-z0-9_-]*)(\\.[a-z]+)");

    /** How a version came to be. */
    public enum Kind {
        /** It was there when the history began. */
        FOUND,
        /** An editor or a command wrote it. */
        SAVED,
        /** Somebody changed the file outside of the game. */
        BY_HAND,
        /** An earlier version was brought back. */
        RESTORED,
        /** Not a version: from here on there was no file. */
        DELETED;

        String key() { return name().toLowerCase(Locale.ROOT).replace('_', '-'); }

        static Optional<Kind> of(String key) {
            return Stream.of(values()).filter(kind -> kind.key().equals(key)).findFirst();
        }
    }

    /** @param author who did it, or empty when nobody knows */
    public record Version(int number, Instant at, Kind kind, String author) {}

    /** What is known about one file, the newest version first. */
    public record Entry(String file, List<Version> versions) {
        public Entry { versions = List.copyOf(versions); }

        public Version newest() { return versions.get(0); }

        public boolean isDeleted() { return newest().kind() == Kind.DELETED; }

        public Optional<Version> version(int number) {
            return versions.stream().filter(one -> one.number() == number && one.kind() != Kind.DELETED).findFirst();
        }
    }

    /** Ends the time in which somebody's name goes on what is saved. */
    public interface Authorship extends AutoCloseable {
        @Override void close();
    }

    private final Path root;
    private final Clock clock;
    private IntSupplier keep = () -> KEEP;
    /** The folders that are watched, by the first part of the names of their files. */
    private final Map<String, Path> folders = new LinkedHashMap<>();
    /** Newest last. */
    private final Map<String, List<Version>> versions = new TreeMap<>();
    private final ThreadLocal<String> author = ThreadLocal.withInitial(() -> "");

    public FileHistory(Path root, Path definitions) { this(root, definitions, Clock.systemUTC()); }

    FileHistory(Path root, Path definitions, Clock clock) {
        this.root = root.toAbsolutePath().normalize();
        this.clock = clock;
        folders.put("", definitions.toAbsolutePath().normalize());
        readFolder();
    }

    /** Also keeps the files of a folder outside of the definitions; their names begin with {@code prefix/}. */
    public FileHistory with(String prefix, Path folder) {
        folders.put(prefix + "/", folder.toAbsolutePath().normalize());
        return this;
    }

    /** @param number how many versions to go back to; asked again whenever a file is saved or loaded */
    public FileHistory keeping(IntSupplier number) {
        keep = number;
        return this;
    }

    private void readFolder() {
        if (!Files.isDirectory(root)) return;
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile).forEach(copy -> parse(copy).ifPresent(version -> versions
                    .computeIfAbsent(slashes(root.relativize(copy.getParent())), key -> new ArrayList<>()).add(version)));
        } catch (IOException | java.io.UncheckedIOException e) {
            LOGGER.warn("The earlier versions in {} cannot be read: {}", root, e.toString());
        }
        versions.values().forEach(list -> list.sort(Comparator.comparingInt(Version::number)));
    }

    private static Optional<Version> parse(Path copy) {
        Matcher name = NAME.matcher(copy.getFileName().toString());
        if (!name.matches()) return Optional.empty();
        try {
            Instant at = Instant.from(TIME.parse(name.group(2)));
            return Kind.of(name.group(3)).map(kind ->
                    new Version(Integer.parseInt(name.group(1)), at, kind, name.group(4)));
        } catch (DateTimeParseException notOurs) {
            return Optional.empty();
        }
    }

    // ---- names ----

    private static String slashes(Path relative) { return relative.toString().replace('\\', '/'); }

    /** What a file is called here, such as {@code npcs/miller.yaml}; empty for one that is not kept. */
    public Optional<String> nameOf(Path file) {
        Path full = file.toAbsolutePath().normalize();
        return folders.entrySet().stream().filter(one -> full.startsWith(one.getValue()) && !full.equals(one.getValue()))
                .map(one -> one.getKey() + slashes(one.getValue().relativize(full))).findFirst();
    }

    /** Where a file belongs. Refuses names that lead out of the folders. */
    public Path pathOf(String file) {
        String prefix = folders.keySet().stream().filter(one -> !one.isEmpty() && file.startsWith(one)).findFirst().orElse("");
        Path folder = folders.get(prefix);
        Path path = folder.resolve(file.substring(prefix.length())).normalize();
        if (!path.startsWith(folder) || path.equals(folder)) throw new IllegalArgumentException("Not a file: " + file);
        return path;
    }

    private Path copyOf(String file, Version version) {
        String ending = file.substring(file.lastIndexOf('.')).toLowerCase(Locale.ROOT);
        return root.resolve(file).resolve(String.format(Locale.ROOT, "%06d_%s_%s_%s%s", version.number(),
                TIME.format(version.at()), version.kind().key(), version.author(), ending));
    }

    // ---- looking ----

    /** Every file with a history, the last one changed first. */
    public synchronized List<Entry> entries() {
        return versions.keySet().stream().map(file -> entry(file).orElseThrow())
                .sorted(Comparator.comparing((Entry one) -> one.newest().at()).reversed()).toList();
    }

    public synchronized Optional<Entry> entry(String file) {
        List<Version> known = versions.get(file);
        return known == null || known.isEmpty() ? Optional.empty() : Optional.of(new Entry(file, newestFirst(known)));
    }

    public synchronized byte[] read(String file, int number) throws IOException {
        Version version = entry(file).flatMap(entry -> entry.version(number))
                .orElseThrow(() -> new IOException(file + " has no version " + number));
        return Files.readAllBytes(copyOf(file, version));
    }

    // ---- keeping ----

    /** Until this is closed, what this thread saves was saved by {@code name}. */
    public Authorship by(String name) {
        String before = author.get();
        author.set(name == null ? "" : name.equals(THE_MOD) ? name : name.replaceAll("[^A-Za-z0-9_-]", "-"));
        return () -> author.set(before);
    }

    /** Call before a file is overwritten or deleted: keeps what somebody wrote into it outside of the game. */
    public synchronized void before(Path file) {
        nameOf(file).ifPresent(name -> keep(name, file, versions.containsKey(name) ? Kind.BY_HAND : Kind.FOUND, ""));
    }

    /** Call once a file is written. */
    public synchronized void after(Path file, boolean restored) {
        nameOf(file).ifPresent(name -> keep(name, file, restored ? Kind.RESTORED : Kind.SAVED, author.get().equals(THE_MOD) ? "" : author.get()));
    }

    /** Call once a file is deleted. What the mod made for itself and takes away again is forgotten. */
    public synchronized void deleted(Path file) {
        nameOf(file).ifPresent(name -> {
            if (author.get().equals(THE_MOD)) drop(name);
            else markDeleted(name, author.get());
        });
    }

    /** Call when files were loaded: whatever is new, different or gone was changed outside of the game. */
    public synchronized void found(Collection<Path> files) {
        files.forEach(this::before);
        for (String name : List.copyOf(versions.keySet())) {
            // Only the definitions: other worlds may use the other folders as well.
            boolean definition = folders.keySet().stream().noneMatch(one -> !one.isEmpty() && name.startsWith(one));
            if (definition && Files.notExists(pathOf(name))) markDeleted(name, "");
        }
        List.copyOf(versions.keySet()).forEach(this::thinOut); // the server may keep fewer than it did
        Instant longAgo = clock.instant().minus(KEEP_DELETED_FOR);
        entries().stream().filter(Entry::isDeleted).skip(KEEP_DELETED)
                .filter(old -> old.newest().at().isBefore(longAgo)).forEach(old -> drop(old.file()));
    }

    private static Version last(List<Version> known) { return known.get(known.size() - 1); }

    private static List<Version> newestFirst(List<Version> known) {
        List<Version> turned = new ArrayList<>(known);
        Collections.reverse(turned);
        return turned;
    }

    private void keep(String name, Path file, Kind kind, String who) {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || name.lastIndexOf('.') < 0) return;
        List<Version> known = versions.getOrDefault(name, List.of());
        try {
            byte[] content = Files.readAllBytes(file);
            Version newest = known.isEmpty() ? null : last(known);
            if (newest != null && newest.kind() != Kind.DELETED && isCopy(name, newest, content)) return;
            add(name, kind, who, content);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("This version of {} could not be kept: {}", name, e.toString());
        }
    }

    private boolean isCopy(String name, Version version, byte[] content) {
        try {
            Path copy = copyOf(name, version);
            return Files.size(copy) == content.length && java.util.Arrays.equals(Files.readAllBytes(copy), content);
        } catch (IOException gone) {
            return false;
        }
    }

    private void markDeleted(String name, String who) {
        List<Version> known = versions.get(name);
        if (known == null || last(known).kind() == Kind.DELETED) return;
        try {
            add(name, Kind.DELETED, who, new byte[0]);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("It could not be written down that {} is gone: {}", name, e.toString());
        }
    }

    private void add(String name, Kind kind, String who, byte[] content) throws IOException {
        List<Version> known = versions.getOrDefault(name, List.of());
        Version version = new Version(known.isEmpty() ? 1 : last(known).number() + 1,
                Instant.ofEpochMilli(clock.millis()), kind, who);
        Path copy = copyOf(name, version);
        Files.createDirectories(copy.getParent());
        Path unfinished = copy.resolveSibling(copy.getFileName() + ".tmp");
        try {
            Files.write(unfinished, content);
            try {
                Files.move(unfinished, copy, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(unfinished, copy);
            }
        } finally {
            Files.deleteIfExists(unfinished);
        }
        versions.computeIfAbsent(name, key -> new ArrayList<>()).add(version);
        thinOut(name);
    }

    /** Keeps the newest version and as many before it as the server wants. */
    private void thinOut(String name) {
        List<Version> known = versions.get(name);
        long contents = known.stream().filter(one -> one.kind() != Kind.DELETED).count();
        while (contents > keep.getAsInt() + 1 || known.get(0).kind() == Kind.DELETED) {
            Version oldest = known.remove(0);
            if (oldest.kind() != Kind.DELETED) contents--;
            remove(copyOf(name, oldest));
        }
    }

    private void drop(String name) {
        List<Version> known = versions.remove(name);
        if (known == null) return;
        known.forEach(version -> remove(copyOf(name, version)));
        remove(root.resolve(name));
    }

    private static void remove(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            LOGGER.warn("The old version {} could not be removed: {}", path, e.toString());
        }
    }
}
