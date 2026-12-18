package org.opsli.modulars.generator.table.design;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.opsli.modulars.generator.table.design.TableDraft.invalid;

/** 仅信任运维明确允许的完整 HTTPS 目标。加密主密钥与数据库分开保管。 */
@Component
public final class ModelCredentials {
    private final SecretKeySpec master;
    private final Set<String> destinations = new HashSet<>();
    private final SecureRandom random = new SecureRandom();

    public ModelCredentials(@Value("${opsli.design.master-key:}") String key,
                            @Value("${opsli.design.allowed-endpoints:}") String allowed) {
        SecretKeySpec parsed = null;
        try {
            byte[] bytes = Base64.getDecoder().decode(key.strip());
            if (bytes.length == 32) parsed = new SecretKeySpec(bytes, "AES");
            Arrays.fill(bytes, (byte) 0);
        } catch (IllegalArgumentException ignored) {
            // 配置错误时禁用远程服务，离线和本机仍可用
        }
        master = parsed;
        for (String url : allowed.split(",")) {
            String normalized = normalize(url.strip());
            if (normalized != null) destinations.add(normalized);
        }
    }

    private static String normalize(String input) {
        if (input == null || input.isBlank() || input.length() > 512) return null;
        try {
            URI uri = URI.create(input);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null ||
                    uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null ||
                    uri.getPort() == 0 || uri.getPort() > 65535 || uri.getRawAuthority().endsWith(":")) return null;
            String path = uri.getRawPath().replaceFirst("/$", "");
            if (!path.matches("(/[a-zA-Z0-9._~-]+)*") || !uri.normalize().equals(uri)) return null;
            if (path.isEmpty()) path = "/v1";
            if (!path.endsWith("/chat/completions")) path += "/chat/completions";
            String target = "https://" + uri.getRawAuthority().toLowerCase(java.util.Locale.ROOT) + path;
            return target.length() <= 512 ? target : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    boolean ready() { return master != null && !destinations.isEmpty(); }

    boolean allowed(String url) { return ready() && destinations.contains(normalize(url)); }

    String endpoint(String input) {
        if (!ready()) throw invalid("自定义模型未就绪，请检查服务端主密钥和允许地址");
        String endpoint = normalize(input);
        if (!destinations.contains(endpoint)) throw invalid("请输入服务端允许的 HTTPS API 地址，不含凭据、查询参数或片段");
        return endpoint;
    }

    private Cipher cipher(int mode, byte[] nonce, String tenant, String endpoint) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, master, new GCMParameterSpec(128, nonce));
        cipher.updateAAD(("opsli-model-v1\n" + tenant + "\n" + endpoint).getBytes(UTF_8));
        return cipher;
    }

    String seal(String tenant, String url, String secret) {
        if (secret == null || !secret.matches("[!-~]{1,2048}")) throw invalid("请输入有效的 API Key，不能含空格或换行");
        String address = endpoint(url);
        byte[] nonce = new byte[12];
        random.nextBytes(nonce);
        try {
            byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, nonce, tenant, address).doFinal(secret.getBytes(UTF_8));
            return "v1." + Base64.getEncoder().encodeToString(ByteBuffer.allocate(nonce.length + encrypted.length)
                    .put(nonce).put(encrypted).array());
        } catch (GeneralSecurityException ex) {
            throw invalid("密钥加密失败，配置未保存");
        }
    }

    String open(String tenant, String url, String sealed) {
        String address = endpoint(url);
        try {
            if (sealed == null || !sealed.startsWith("v1.")) throw new IllegalArgumentException();
            byte[] bytes = Base64.getDecoder().decode(sealed.substring(3));
            if (bytes.length < 29) throw new IllegalArgumentException();
            Cipher decrypt = cipher(Cipher.DECRYPT_MODE, Arrays.copyOf(bytes, 12), tenant, address);
            return new String(decrypt.doFinal(bytes, 12, bytes.length - 12), UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            throw invalid("服务密钥不可用，请核对主密钥或重新输入 API Key");
        }
    }
}
