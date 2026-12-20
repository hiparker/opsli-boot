package org.opsli.modulars.generator.table.design;

import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

import static org.opsli.modulars.generator.table.design.TableDraft.invalid;

/** 由部署指定独立的持久目录。已有外部密钥、密钥文件或密文时禁止重新生成。 */
final class ModelMasterKey {
    private final boolean external;
    private final SecretKeySpec configured;
    private final Path directory;

    ModelMasterKey(String value, String directory) {
        external = !value.isBlank();
        configured = external ? decode(value.strip()) : null;
        this.directory = directory.isBlank() ? null : Path.of(directory).normalize();
    }

    private static SecretKeySpec decode(String encoded) {
        try {
            byte[] bytes = Base64.getDecoder().decode(encoded);
            try {
                return bytes.length == 32 ? new SecretKeySpec(bytes, "AES") : null;
            } finally {
                Arrays.fill(bytes, (byte) 0);
            }
        } catch (IllegalArgumentException invalidKey) {
            return null;
        }
    }

    private Path file() { return directory.resolve("model.key"); }

    private boolean privateDirectory() throws IOException {
        return directory != null && directory.isAbsolute()
                && Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
                && directory.toRealPath().equals(directory)
                && Files.getPosixFilePermissions(directory).equals(PosixFilePermissions.fromString("rwx------"));
    }

    SecretKeySpec read() {
        if (external) return configured;
        try {
            if (!privateDirectory() || !Files.isRegularFile(file(), LinkOption.NOFOLLOW_LINKS)
                    || !Files.getPosixFilePermissions(file()).equals(PosixFilePermissions.fromString("rw-------"))
                    || Files.size(file()) != 44) return null;
            return decode(Files.readString(file()));
        } catch (IOException | UnsupportedOperationException | SecurityException ignored) {
            return null;
        }
    }

    String status(boolean used) {
        if (read() != null) return external ? "EXTERNAL" : "READY";
        if (external || used) return "RESTORE";
        if (directory == null || !directory.isAbsolute()) return "NO_DIRECTORY";
        try {
            if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) return "EMPTY";
            if (!privateDirectory() || !Files.isWritable(directory)) return "NO_DIRECTORY";
            return Files.notExists(file(), LinkOption.NOFOLLOW_LINKS) ? "EMPTY" : "RESTORE";
        } catch (IOException | UnsupportedOperationException | SecurityException ignored) {
            return "NO_DIRECTORY";
        }
    }

    void initialize() {
        if (!"EMPTY".equals(status(false))) throw invalid("无法初始化，请检查持久目录或恢复原有主密钥");
        byte[] raw = new byte[32];
        new SecureRandom().nextBytes(raw);
        try {
            Files.createDirectories(directory, PosixFilePermissions.asFileAttribute(
                    PosixFilePermissions.fromString("rwx------")));
            if (!privateDirectory()) throw invalid("请设置独立的私有持久目录");
            // 只创建新文件，不覆盖并发初始化或运维恢复的密钥。
            Files.createFile(file(), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            Files.write(file(), Base64.getEncoder().encode(raw), StandardOpenOption.WRITE,
                    StandardOpenOption.SYNC, LinkOption.NOFOLLOW_LINKS);
            if (read() == null) throw invalid("主密钥文件校验失败，请检查持久目录");
        } catch (IOException | UnsupportedOperationException | SecurityException ignored) {
            throw invalid("主密钥初始化失败，请检查持久目录和文件权限");
        } finally {
            Arrays.fill(raw, (byte) 0);
        }
    }
}
