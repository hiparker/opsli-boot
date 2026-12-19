package org.opsli.modulars.search;

import org.opsli.common.exception.ServiceException;
import org.opsli.core.utils.TenantDictionary;
import org.opsli.core.utils.UserUtil;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.*;

@Component
final class ImportTickets {
    private static final Duration TTL = Duration.ofMinutes(10);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final RedisTemplate<String,Object> redis;

    ImportTickets(RedisTemplate<String,Object> redis) { this.redis = redis; }

    static String fingerprint(String resource, MultipartFile file, List<String> mapping, List<?> schema) {
        var scope = TenantDictionary.scope();
        var user = UserUtil.getUser();
        if (user == null || user.getId() == null || !scope.tenant().equals(user.getTenantId()))
            throw new ServiceException(50183, "请重新登录以确认当前身份");
        try (var input = file.getInputStream()) {
            var hash = MessageDigest.getInstance("SHA-256");
            hash.update(JSON.writeValueAsBytes(List.of(scope, user.getId(), resource, mapping, schema)));
            var buffer = new byte[8192];
            int n;
            while ((n = input.read(buffer)) != -1) hash.update(buffer, 0, n);
            return "opsli:smart-import:" + HexFormat.of().formatHex(hash.digest());
        } catch (IOException | NoSuchAlgorithmException ex) {
            throw new ServiceException(50183, "无法核对导入文件");
        }
    }

    String issue(String fingerprint) {
        String token = UUID.randomUUID().toString();
        redis.opsForValue().set(fingerprint + ":preview:" + token, 1, TTL);
        return token;
    }

    void claim(String fingerprint, String token) {
        if (!token.matches("[a-f0-9-]{36}") ||
                redis.opsForValue().getAndDelete(fingerprint + ":preview:" + token) == null)
            throw new ServiceException(50183, "预检已失效、已提交或文件有变化，请重新预检");
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(fingerprint + ":submitted", 1, TTL)))
            throw new ServiceException(50183, "相同文件和映射已提交，请核对列表，勿重复导入");
    }

    void failed(String fingerprint) {
        redis.delete(fingerprint + ":submitted");
    }
}
