package org.opsli.plugins.generator.strategy.create;

import org.opsli.plugins.generator.exception.GeneratorException;
import org.opsli.plugins.generator.msg.GeneratorMsg;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.TreeSet;

/** 文件编号仅在当前预览内有效，按路径排序，下载不接受客户端提供的路径或内容。 */
public record CodePreview(String stamp, String fingerprint, List<Source> files, List<String> changes) {
    public CodePreview(String stamp, String fingerprint, List<Source> files) {
        this(stamp, fingerprint, files, null);
    }

    static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("uuuuMMddHHmmss")
            .withResolverStyle(java.time.format.ResolverStyle.STRICT);

    public record Source(String path, String content) {
        public Source {
            if (path.isBlank() || path.startsWith("/") || path.contains("\\") || path.contains(":")
                    || path.chars().anyMatch(Character::isISOControl)) {
                throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_PATH);
            }
            for (String part : path.split("/", -1)) {
                if (part.isBlank() || part.equals(".") || part.equals("..")) {
                    throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_PATH);
                }
            }
        }
    }

    static LocalDateTime renderTime(String stamp) {
        if (stamp == null) return LocalDateTime.now().withNano(0);
        try {
            LocalDateTime time = LocalDateTime.parse(stamp, FORMAT);
            LocalDateTime now = LocalDateTime.now();
            if (time.isAfter(now.plusMinutes(1)) || time.isBefore(now.minusMinutes(30))) throw stale();
            return time;
        } catch (DateTimeParseException e) {
            throw stale();
        }
    }

    static CodePreview from(String stamp, List<Source> sources) {
        if (sources.isEmpty()) throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_SELECTION);
        var files = sources.stream().sorted(java.util.Comparator.comparing(Source::path)).toList();
        var paths = new HashSet<String>();
        try {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            hash.update(stamp.getBytes(StandardCharsets.UTF_8));
            for (Source file : files) {
                if (!paths.add(file.path())) throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_PATH);
                for (String value : List.of(file.path(), file.content())) {
                    byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
                    hash.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());
                    hash.update(bytes);
                }
            }
            return new CodePreview(stamp, HexFormat.of().formatHex(hash.digest()), files);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public void verifyFingerprint(String expected) {
        if (!fingerprint.equals(expected)) throw stale();
    }

    public List<Source> select(String expected, String selected) {
        verifyFingerprint(expected);
        if (selected == null || selected.isBlank()) throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_SELECTION);
        var indices = new TreeSet<Integer>();
        for (String part : selected.split(",", -1)) {
            int index = part.matches("[0-9]{1,8}") ? Integer.parseInt(part) : -1;
            if (index < 0 || index >= files.size() || !indices.add(index)) {
                throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_SELECTION);
            }
        }
        return indices.stream().map(files::get).toList();
    }

    private static GeneratorException stale() {
        return new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_STALE);
    }
}
