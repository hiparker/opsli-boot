package org.opsli.modulars.generator.table.design;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import java.net.URI;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.opsli.modulars.generator.table.design.TableDraft.invalid;

/** 按完整对话接口匹配，部署白名单优先。加密主密钥与数据库分开保管。 */
@Component
public final class ModelCredentials {
    private final ModelMasterKey keys;
    private final Set<String> destinations = new TreeSet<>();
    private final boolean restricted;
    private final boolean unlistedAllowed;
    private final SecureRandom random = new SecureRandom();

    ModelCredentials(String key, String allowed) {
        this(key, allowed, "");
    }

    @Autowired
    public ModelCredentials(@Value("${opsli.design.master-key:}") String key,
                            @Value("${opsli.design.allowed-endpoints:}") String allowed,
                            @Value("${opsli.design.key-directory:}") String directory) {
        keys = new ModelMasterKey(key, directory);
        restricted = !allowed.isBlank();
        unlistedAllowed = !restricted;
        for (String url : allowed.split(",")) {
            String normalized = normalize(url.strip());
            if (normalized != null) destinations.add(normalized);
        }
    }

    private ModelCredentials(ModelCredentials deployment, String saved) {
        keys = deployment.keys;
        restricted = deployment.restricted;
        unlistedAllowed = false;
        for (String url : saved.lines().toList()) {
            if (url.equals(normalize(url)) && deployment.permits(url)) destinations.add(url);
        }
    }

    ModelCredentials scoped(String saved) {
        return saved == null ? this : new ModelCredentials(this, saved);
    }

    List<String> addresses() { return List.copyOf(destinations); }
    boolean restricted() { return restricted; }
    String keyState(boolean used) { return keys.status(used); }
    void initializeKey() { keys.initialize(); }

    static boolean localHttp(String url) {
        return url.startsWith("http://") && loopback(URI.create(url).getHost());
    }

    private static boolean loopback(String host) {
        return "127.0.0.1".equals(host) || "localhost".equalsIgnoreCase(host) || "[::1]".equals(host);
    }

    String validateEndpoints(List<?> addresses) {
        if (addresses.size() > 32) throw invalid("最多允许 32 个地址");
        var checked = new TreeSet<String>();
        for (Object value : addresses) {
            String url = value instanceof String entry ? normalize(entry.strip()) : null;
            if (!permits(url))
                throw invalid("请填写 HTTPS 或后端本机 HTTP 地址，并核对运维允许范围");
            if (!checked.add(url)) throw invalid("请删除补全后重复的服务地址");
        }
        return String.join("\n", checked);
    }

    // 内网与公网使用同一名单策略。保留特殊用途地址保护，禁止转到链路本地服务。
    void checkDestination(String address) {
        String target = normalize(address);
        if (!permits(target)) throw invalid("服务地址不在当前允许范围内");
        if (restricted || localHttp(target)) return;
        String host = URI.create(target).getHost();
        try {
            for (var ip : java.net.InetAddress.getAllByName(host)) {
                byte[] bytes = ip.getAddress();
                int first = bytes[0] & 255, second = bytes[1] & 255;
                if (ip.isLoopbackAddress() && loopback(host)) continue;
                if (bytes.length == 16 && (first & 0xfe) == 0xfc) continue;
                if (ip.isAnyLocalAddress() || ip.isLinkLocalAddress() || ip.isLoopbackAddress()
                        || ip.isMulticastAddress()
                        || (bytes.length == 16 ? (first & 0xe0) != 0x20
                            : first == 0 || first >= 240 || first == 100 && second >= 64 && second <= 127
                                || first == 198 && (second == 18 || second == 19)))
                    throw invalid("服务解析到不可用的保留地址，请检查域名解析或代理设置");
            }
        } catch (java.net.UnknownHostException ex) {
            throw invalid("无法解析服务地址，请核对后重试");
        }
    }

    private static String normalize(String input) {
        if (input == null || input.isBlank() || input.length() > 512) return null;
        try {
            URI uri = URI.create(input);
            boolean http = "http".equalsIgnoreCase(uri.getScheme()) && loopback(uri.getHost());
            if ((!http && !"https".equalsIgnoreCase(uri.getScheme())) || uri.getHost() == null ||
                    uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null ||
                    uri.getPort() == 0 || uri.getPort() > 65535 || uri.getRawAuthority().endsWith(":")) return null;
            String path = uri.getRawPath().replaceFirst("/$", "");
            if (!path.matches("(/[a-zA-Z0-9._~-]+)*") || path.equals("/..") || path.startsWith("/../")
                    || !uri.normalize().equals(uri)) return null;
            if (path.isEmpty()) path = "/v1";
            if (!path.endsWith("/chat/completions")) path += "/chat/completions";
            String authority = uri.getRawAuthority().toLowerCase(java.util.Locale.ROOT);
            // 本机明文连接固定到回环 IP，不通过 DNS 再解析 localhost。
            if (http && "localhost".equalsIgnoreCase(uri.getHost()))
                authority = "127.0.0.1" + (uri.getPort() == -1 ? "" : ":" + uri.getPort());
            String target = (http ? "http://" : "https://") + authority + path;
            return target.length() <= 512 ? target : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    boolean ready() { return (unlistedAllowed || !destinations.isEmpty()) && keys.read() != null; }

    private boolean permits(String normalized) {
        return normalized != null && (unlistedAllowed || destinations.contains(normalized));
    }

    boolean permitsEndpoint(String url) {
        return permits(normalize(url));
    }

    boolean allowed(String url) {
        return permitsEndpoint(url) && keys.read() != null;
    }

    String endpoint(String input) {
        if (!ready()) throw invalid("请在 AI 全局设置中检查主密钥和地址限制");
        String endpoint = normalize(input);
        if (endpoint == null) throw invalid("请输入 HTTPS 地址，HTTP 仅支持后端本机 localhost、127.0.0.1 或 [::1]");
        if (!permits(endpoint)) throw invalid("地址不在允许范围内，请核对运维和 AI 全局设置的白名单");
        return endpoint;
    }

    private Cipher cipher(int mode, byte[] nonce, String tenant, String endpoint) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, keys.read(), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(("opsli-model-v1\n" + tenant + "\n" + endpoint).getBytes(UTF_8));
        return cipher;
    }

    String seal(String tenant, String url, String secret) {
        String address = endpoint(url);
        if (secret == null || (!secret.matches("[!-~]{1,2048}") && !(secret.isEmpty() && localHttp(address))))
            throw invalid("请输入有效的 API Key，不能含空格或换行");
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
            if (bytes.length < (localHttp(address) ? 28 : 29)) throw new IllegalArgumentException();
            Cipher decrypt = cipher(Cipher.DECRYPT_MODE, Arrays.copyOf(bytes, 12), tenant, address);
            return new String(decrypt.doFinal(bytes, 12, bytes.length - 12), UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            throw invalid("服务密钥不可用，请核对主密钥或重新输入 API Key");
        }
    }
}
