package org.opsli.modulars.generator.table.design;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opsli.common.exception.ServiceException;
import org.opsli.common.utils.FieldUtil;
import org.opsli.core.base.entity.BaseEntity;
import org.opsli.core.persistence.Page;
import org.opsli.core.persistence.querybuilder.ListStatistics;
import org.opsli.core.persistence.querybuilder.WebQueryBuilder;
import org.opsli.modulars.gentest.carinfo.entity.TestCar;
import org.opsli.modulars.gentest.carinfo.mapper.TestCarMapper;
import org.opsli.modulars.gentest.carinfo.web.TestCarRestController;
import org.opsli.modulars.gentest.user.entity.TestUser;
import org.opsli.modulars.gentest.user.mapper.TestUserMapper;
import org.opsli.modulars.gentest.user.web.TestUserRestController;
import org.opsli.modulars.system.dict.entity.SysDict;
import org.opsli.modulars.system.dict.mapper.DictMapper;
import org.opsli.modulars.system.dict.web.DictRestController;
import org.opsli.modulars.system.options.entity.SysOptions;
import org.opsli.modulars.system.options.mapper.SysOptionsMapper;
import org.opsli.modulars.system.options.web.SysOptionsRestController;
import org.opsli.modulars.system.role.entity.SysRole;
import org.opsli.modulars.system.role.mapper.RoleMapper;
import org.opsli.modulars.system.role.web.RoleRestController;
import org.opsli.modulars.test.entity.TestEntity;
import org.opsli.modulars.test.mapper.TestMapper;
import org.opsli.modulars.test.web.TestRestController;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 使用内置列表实际的控制器声明、实体和 Mapper 验证筛选与分组。 */
class SmartTableTest {
    @AfterEach void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test void businessTables() throws Exception {
        check(new TestRestController(), TestEntity.class, TestMapper.class, "name", "type");
        check(new TestUserRestController(), TestUser.class, TestUserMapper.class, "name", "birth");
        check(new TestCarRestController(), TestCar.class, TestCarMapper.class, "carBrand", "produceData");
    }

    @Test void localOnlySystemTables() throws Exception {
        check(new RoleRestController(), SysRole.class, RoleMapper.class, "roleName", "label");
        check(new DictRestController(), SysDict.class, DictMapper.class, "typeName", "typeCode");
        check(new SysOptionsRestController(), SysOptions.class, SysOptionsMapper.class, "optionName", "optionCode");
    }

    private <T extends BaseEntity> void check(Object controller, Class<T> entity,
            Class<? extends BaseMapper<T>> mapperType, String name, String dimension) throws Exception {
        var db = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL", "sa", "");
        var config = new MybatisConfiguration();
        config.setEnvironment(new Environment("test", new JdbcTransactionFactory(), db));
        config.addMapper(mapperType);
        try (var session = new MybatisSqlSessionFactoryBuilder().build(config).openSession();
             var sql = session.getConnection().createStatement()) {
            var table = TableInfoHelper.getTableInfo(entity).getTableName();
            boolean monthly = dimension.equals("birth") || dimension.equals("produceData");
            sql.execute("create table " + table + "(" + FieldUtil.humpToUnderline(name) + " varchar, "
                    + FieldUtil.humpToUnderline(dimension) + (monthly ? " date" : " varchar") + ", deleted int)");
            sql.execute("insert into " + table + " values ('甲一','2026-01-01',0),"
                    + "('乙二','2026-01-01',0),('丙三','2026-02-01',0)");
            var request = new MockHttpServletRequest();
            request.setAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE, new HandlerMethod(controller,
                    controller.getClass().getMethod("findPage", Integer.class, Integer.class,
                            jakarta.servlet.http.HttpServletRequest.class)));
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
            request.addParameter(name + "_LIKE", "甲", "乙");
            request.setParameter("statsGroup", dimension);
            var query = (ListStatistics<T>) new WebQueryBuilder<>(entity, request.getParameterMap()).build();
            var page = new Page<T, org.opsli.api.base.warpper.ApiWrapper>(1, 6);
            assertTrue(query.summarize(page, session.getMapper(mapperType)));
            var groups = page.getPageData().getStatistics().groups();
            assertEquals(1, groups.size());
            assertEquals(2, groups.getFirst().count());
            assertEquals(monthly ? "2026-01" : "2026-01-01", groups.getFirst().value());
            request.setParameter("statsGroup", entity == SysOptions.class ? "optionValue" : "tenantId");
            assertThrows(ServiceException.class, () -> new WebQueryBuilder<>(entity, request.getParameterMap()).build());
        }
    }
}
