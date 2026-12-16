package org.opsli.core.filters.interceptor;

import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Invocation;
import org.junit.jupiter.api.Test;
import org.opsli.core.autoconfigure.properties.EncryptProperties;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class MybatisCryptoInterceptorTest {

    @Test
    void propagatesFailureWithoutRepeatingTheWrite() throws Exception {
        var calls = new AtomicInteger();
        var failure = new SQLException("duplicate key");
        var executor = Proxy.newProxyInstance(Executor.class.getClassLoader(),
                new Class<?>[]{Executor.class}, (proxy, method, args) -> {
                    calls.incrementAndGet();
                    throw failure;
                });
        var update = Executor.class.getMethod("update", MappedStatement.class, Object.class);
        var invocation = new Invocation(executor, update, new Object[]{null, null});
        var interceptor = new MybatisCryptoInterceptor(new EncryptProperties());

        var thrown = assertThrows(InvocationTargetException.class, () -> interceptor.intercept(invocation));
        assertSame(failure, thrown.getCause());
        assertEquals(1, calls.get());
    }
}
