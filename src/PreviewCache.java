package ru.pmtools.holsttablet;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.regex.Pattern;

/** Private directory, one worker thread. Neither URLs nor titles are put in filenames. */
final class PreviewCache {
    static final int MIB = 1024 * 1024;
    static final int[] SIZES = {8, 16, 32, 64, 128, 256, 512};
    private static final Pattern NAME = Pattern.compile("[a-f0-9]{64}_[a-f0-9]{64}\\.jpg");
    private final File dir;
    private long limit;

    static int limitIndex(int mb) {
        for (int i=0; i<SIZES.length; ++i) if (SIZES[i] == mb) return i;
        return 3;
    }

    static final class Entry {
        final File file;
        final long time, bytes;
        final String key;

        Entry(File file) {
            this.file = file;
            key = file.getName().substring(0, 64);
            time = file.lastModified();
            bytes = file.length();
        }
    }

    static final class Stats {
        long bytes;
        final ArrayList<Entry> entries = new ArrayList<>();

        ArrayList<Entry> forBoard(String url) {
            String id = key(url);
            ArrayList<Entry> result = new ArrayList<>();
            for (Entry entry : entries) if (id.equals(entry.key)) result.add(entry);
            return result;
        }
    }

    PreviewCache(File dir) { this.dir = dir; }

    static String key(String url) {
        return digest(url.getBytes(StandardCharsets.UTF_8));
    }

    private static String digest(byte[] data) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder id = new StringBuilder(64);
            for (byte b : hash) id.append(Integer.toHexString((b & 255) + 256).substring(1));
            return id.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    Stats inspect() throws IOException {
        Stats stats = new Stats();
        if (!dir.exists()) return stats;
        File[] files = dir.listFiles();
        if (files == null) throw new IOException("Cannot read cache");
        for (File file : files) {
            if (!NAME.matcher(file.getName()).matches() || !file.isFile()) continue;
            Entry entry = new Entry(file);
            stats.entries.add(entry);
            stats.bytes += entry.bytes;
        }
        stats.entries.sort(Comparator.comparingLong((Entry e) -> e.time).reversed());
        return stats;
    }

    void resize(long maxBytes) throws IOException {
        limit = Math.max(0, maxBytes);
        if (dir.isDirectory()) Files.deleteIfExists(new File(dir, "pending.tmp").toPath());
        trim(limit);
    }

    void clear() throws IOException { trim(0); }

    private void trim(long cap) throws IOException {
        Stats stats = inspect();
        for (int i=stats.entries.size()-1; i>=0 && (stats.bytes>cap || cap == 0); i--) {
            Entry entry = stats.entries.get(i);
            Files.deleteIfExists(entry.file.toPath());
            stats.bytes -= entry.bytes;
        }
    }

    void forget(String url) throws IOException {
        for (Entry entry : inspect().forBoard(url)) Files.deleteIfExists(entry.file.toPath());
    }

    void save(String url, byte[] jpg) throws IOException {
        if (jpg.length == 0 || jpg.length > limit) return;
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create cache");
        File target = new File(dir, key(url) + "_" + digest(jpg) + ".jpg");
        if (target.isFile() && target.length() == jpg.length
                && target.setLastModified(System.currentTimeMillis())) return;
        File pending = new File(dir, "pending.tmp");
        try {
            Files.write(pending.toPath(), jpg);
            Files.move(pending.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(pending.toPath());
        }
        trim(limit);
    }
}
