package org.opsli.modulars.system.dict;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.github.pagehelper.PageHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opsli.api.wrapper.system.dict.DictModel;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.base.entity.BaseEntity;
import org.opsli.core.base.service.impl.CrudServiceImpl;
import org.opsli.core.persistence.Page;
import org.opsli.modulars.system.dict.entity.SysDict;
import org.opsli.modulars.system.dict.mapper.DictMapper;

import java.lang.reflect.Proxy;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

class DictPersistenceTest {
    // 只替换数据库边界，保留实际的模型转换、增改分支和分页逻辑
    static class Dictionary extends CrudServiceImpl<DictMapper, SysDict, DictModel> {
        int affected = 1;
        int writes;
        SysDict written;
        String operation;
        boolean counted;

        Dictionary() {
            baseMapper = (DictMapper) Proxy.newProxyInstance(DictMapper.class.getClassLoader(),
                    new Class<?>[]{DictMapper.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "insert", "updateById" -> {
                                writes++;
                                operation = method.getName();
                                written = (SysDict) args[0];
                                return affected;
                            }
                            case "selectList" -> {
                                counted = PageHelper.getLocalPage().isCount();
                                throw new IllegalStateException("query failed");
                            }
                            default -> throw new AssertionError(method);
                        }
                    });
        }

        @Override
        public Class<SysDict> getEntityClass() {
            return SysDict.class;
        }

        @Override
        protected <Q extends BaseEntity> QueryWrapper<Q> addHandler(Class<Q> type, QueryWrapper<Q> query) {
            return query;
        }
    }

    private final Dictionary service = new Dictionary();

    @AfterEach
    void clearPagination() {
        PageHelper.clearPage();
    }

    @Test
    void createDoesNotTrustClientIdentifiersOrAuditFields() {
        var model = new DictModel();
        model.setTypeCode("type");
        model.setId("supplied").setCreateBy("client").setUpdateBy("client")
                .setCreateTime(new Date(0)).setUpdateTime(new Date(0));
        var saved = service.insert(model);
        assertThat(saved.getTypeCode()).isEqualTo("type");
        assertThat(service.operation).isEqualTo("insert");
        assertThat(service.written.getId()).isNull();
        assertThat(service.written.getCreateBy()).isNull();
        assertThat(service.written.getUpdateBy()).isNull();
        assertThat(service.written.getCreateTime()).isNull();
        assertThat(service.written.getUpdateTime()).isNull();
    }

    @Test
    void saveWithIdForwardsVersionButClearsClientUpdateMetadata() {
        var model = new DictModel();
        model.setId("42").setVersion(0).setUpdateBy("client").setUpdateTime(new Date(0));
        service.save(model);
        assertThat(service.operation).isEqualTo("updateById");
        assertThat(service.written.getId()).isEqualTo("42");
        assertThat(service.written.getVersion()).isZero();
        assertThat(service.written.getUpdateBy()).isNull();
        assertThat(service.written.getUpdateTime()).isNull();
    }

    @Test
    void internalInsertCanSupplyAuditFields() {
        var model = new DictModel();
        model.setIzManual(true).setCreateBy("import").setCreateTime(new Date(0));
        service.save(model);
        assertThat(service.written.getCreateBy()).isEqualTo("import");
        assertThat(service.written.getCreateTime()).isEqualTo(new Date(0));
    }

    @Test
    void versionedUpdateDoesNotRetryAsInsertOnConflict() {
        service.affected = 0;
        var model = new DictModel();
        model.setId("42").setVersion(5);
        var error = assertThrows(ServiceException.class, () -> service.save(model));
        assertThat(error.getCode()).isEqualTo(10107);
        assertThat(service.writes).isOne();
        assertThat(service.operation).isEqualTo("updateById");
    }

    @Test
    void zeroRowsWithoutAVersionIsNotReportedAsAVersionConflict() {
        service.affected = 0;
        var model = new DictModel();
        model.setId("42");
        var error = assertThrows(ServiceException.class, () -> service.update(model));
        assertThat(error.getCode()).isEqualTo(10100);
        assertThat(service.writes).isOne();
    }

    @Test
    void failedPageClearsThreadStateBeforeTheNextQuery() {
        var page = new Page<SysDict, DictModel>(2, 10);
        var failure = assertThrows(IllegalStateException.class, () -> service.findPage(page));
        assertThat(failure.getMessage()).isEqualTo("query failed");
        assertThat(service.counted).isTrue();
        assertNull(PageHelper.getLocalPage());
    }

    @Test
    void uncountedPageAlsoClearsStateWhenTheMapperFails() {
        var page = new Page<SysDict, DictModel>(2, 10);
        var failure = assertThrows(IllegalStateException.class, () -> service.findPageNotCount(page));
        assertThat(failure.getMessage()).isEqualTo("query failed");
        assertThat(service.counted).isFalse();
        assertNull(PageHelper.getLocalPage());
    }
}
