package org.opsli;

import org.junit.jupiter.api.Test;
import org.opsli.plugins.oss.OssStorageFactory;
import org.opsli.plugins.oss.enums.OssStorageType;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StorageDependencyTest {
    @Test void starterCanLoadLocalAndUpYunProvidersWithoutExternalJars() throws Exception {
        Class.forName("com.upyun.UpException");
        for (var type : new OssStorageType[]{OssStorageType.LOCAL, OssStorageType.UP_YUN}) {
            assertEquals(type, OssStorageFactory.INSTANCE.getHandle(type).getType());
        }
    }
}
