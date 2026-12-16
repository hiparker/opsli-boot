package org.opsli;

import org.junit.jupiter.api.Test;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.cache.SecurityCache;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.lang.reflect.Proxy;
import java.util.Collection;

import static org.assertj.core.api.Assertions.*;

class CacheRegressionTest {
    static class Cache extends RedisTemplate<String, Object> {
        int deletes;

        @Override public Long delete(Collection<String> keys) {
            deletes++;
            return (long) keys.size();
        }

        @Override
        @SuppressWarnings("unchecked")
        public ValueOperations<String, Object> opsForValue() {
            return (ValueOperations<String, Object>) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{ValueOperations.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "get", "set" -> null;
                        default -> throw new AssertionError(method);
                    });
        }
    }

    @Test
    void sourceFailureDoesNotCreateNegativeCacheOrLeakTheLock() {
        var cache = new Cache();
        assertThatThrownBy(() -> SecurityCache.get(cache, "source", key -> {
            throw new IllegalStateException("database unavailable");
        })).isInstanceOf(IllegalStateException.class).hasMessage("database unavailable");
        assertThat(SecurityCache.get(cache, "source", key -> "recovered")).isEqualTo("recovered");
    }

    @Test
    void interruptedReadKeepsInterruptFlagAndDoesNotReturnMissingData() {
        var cache = new Cache();
        try {
            Thread.currentThread().interrupt();
            assertThatThrownBy(() -> SecurityCache.get(cache, "interrupted", key -> "value"))
                    .isInstanceOf(ServiceException.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void cacheInvalidationIsRepeatedOnlyAfterCommit() {
        PersistenceCompatibilityTest.persistenceContext().run(context -> {
            var tx = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
            var cache = new Cache();
            tx.executeWithoutResult(status -> {
                SecurityCache.remove(cache, "test1", "test2");
                assertThat(cache.deletes).isOne();
                status.setRollbackOnly();
            });
            assertThat(cache.deletes).isOne();
            tx.executeWithoutResult(status -> {
                SecurityCache.remove(cache, "test3", "test4");
                assertThat(cache.deletes).isEqualTo(2);
            });
            assertThat(cache.deletes).isEqualTo(3);
        });
    }
}
