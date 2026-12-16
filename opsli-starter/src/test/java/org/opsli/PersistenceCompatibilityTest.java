package org.opsli;

import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.github.pagehelper.PageInfo;
import com.github.pagehelper.PageInterceptor;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.opsli.api.wrapper.system.dict.DictModel;
import org.opsli.api.wrapper.system.user.UserWebModel;
import org.opsli.common.exception.ServiceException;
import org.opsli.common.utils.WrapperUtil;
import org.opsli.core.autoconfigure.conf.MyBatisPlusConfig;
import org.opsli.core.autoconfigure.properties.EncryptProperties;
import org.opsli.core.base.service.impl.CrudServiceImpl;
import org.opsli.core.filters.interceptor.MybatisAutoFillInterceptor;
import org.opsli.core.filters.interceptor.MybatisCryptoInterceptor;
import org.opsli.core.msg.CoreMsg;
import org.opsli.core.persistence.Page;
import org.opsli.modulars.system.area.mapper.SysAreaMapper;
import org.opsli.modulars.system.dict.entity.SysDict;
import org.opsli.modulars.system.dict.mapper.DictMapper;
import org.opsli.modulars.system.user.entity.SysUser;
import org.opsli.modulars.system.user.entity.SysUserWeb;
import org.opsli.modulars.system.user.mapper.UserMapper;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PersistenceCompatibilityTest {

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import({MyBatisPlusConfig.class, MybatisAutoFillInterceptor.class,
            MybatisCryptoInterceptor.class, EncryptProperties.class, DatabaseProbe.class, DictUpdates.class})
    static class TestConfig {}

    static class DictUpdates extends CrudServiceImpl<DictMapper, SysDict, DictModel> {}

    static class DatabaseProbe {
        @DS("other")
        public String otherDatabase(JdbcTemplate db) {
            return db.queryForObject("select database()", String.class);
        }
    }

    static ApplicationContextRunner persistenceContext() {
        return new ApplicationContextRunner()
                .withUserConfiguration(TestConfig.class)
                .withPropertyValues(
                        "spring.datasource.dynamic.datasource.master.url=jdbc:h2:mem:primarydb;MODE=MySQL",
                        "spring.datasource.dynamic.datasource.master.driver-class-name=org.h2.Driver",
                        "spring.datasource.dynamic.datasource.master.username=sa",
                        "spring.datasource.dynamic.datasource.other.url=jdbc:h2:mem:otherdb;MODE=MySQL",
                        "spring.datasource.dynamic.datasource.other.driver-class-name=org.h2.Driver",
                        "spring.datasource.dynamic.datasource.other.username=sa",
                        "spring.datasource.dynamic.druid.initial-size=1",
                        "spring.datasource.dynamic.druid.validation-query=SELECT 1 FROM DUAL",
                        "mybatis-plus.mapper-locations[0]=classpath*:org/opsli/modulars/**/mapper/xml/*.xml",
                        "mybatis-plus.type-aliases-package=org.opsli.modulars.**.entity",
                        "mybatis-plus.type-aliases-super-type=org.opsli.core.base.entity.BaseEntity",
                        "mybatis-plus.global-config.db-config.update-strategy=not_empty");
    }

    @ParameterizedTest
    @CsvSource({"0,普通用户签名", "1,租户管理员签名"})
    void userPageReturnsSignatureWithoutPasswordFields(String tenantAdmin, String signature) {
        persistenceContext().run(context -> {
            var db = new JdbcTemplate(context.getBean(DataSource.class));
            db.execute("""
                    create table sys_user(id varchar(50) primary key, username varchar(32),
                      password varchar(200), password_level varchar(50), no varchar(32), real_name varchar(50),
                      enable char(1), mobile varchar(15), email varchar(100), avatar varchar(255),
                      sign varchar(255), login_ip varchar(50), remark varchar(255), tenant_id varchar(50),
                      iz_tenant_admin char(1), enable_switch_tenant char(1), deleted char(1),
                      create_by varchar(50), create_time timestamp, update_by varchar(50),
                      update_time timestamp, version int)
                    """);
            db.execute("create table sys_user_org_ref(user_id varchar(50))");
            db.execute("create table sys_user_role_ref(user_id varchar(50), role_id varchar(50))");
            db.execute("create table sys_role(id varchar(50), role_name varchar(50))");

            var mapper = context.getBean(UserMapper.class);
            var user = new SysUser();
            user.setUsername("test-user");
            user.setPassword("test-hash");
            user.setPasswordLevel("2");
            user.setSign(signature);
            user.setIzTenantAdmin(tenantAdmin);
            user.setTenantId("1");
            user.setCreateBy("test").setUpdateBy("test");
            assertThat(mapper.insert(user)).isOne();
            assertThat(db.queryForObject("select sign from sys_user where id=?", String.class, user.getId()))
                    .isEqualTo(signature);

            boolean admin = "1".equals(tenantAdmin);
            var query = new QueryWrapper<SysUserWeb>()
                    .eq(admin, "iz_tenant_admin", "1")
                    .notIn(!admin, "iz_tenant_admin", "1")
                    .eq("a.deleted", "0").groupBy("a.id", "b.user_id");
            var page = new Page<SysUserWeb, UserWebModel>(1, 10);
            page.pageHelperBegin();
            try {
                var rows = mapper.findList(query);
                var models = WrapperUtil.transformInstance(rows, UserWebModel.class);
                assertThat(models).singleElement().satisfies(model -> {
                    assertThat(model.getSign()).isEqualTo(signature);
                    assertThat(model.getPassword()).isNull();
                    assertThat(model.getPasswordLevel()).isNull();
                });
            } finally {
                page.pageHelperEnd();
            }
        });
    }

    @Test
    void verifiesMapperPluginsAndRoutingWithoutExternalServices() {
        persistenceContext()
                .run(context -> {
                    assertThat(context).hasSingleBean(SqlSessionFactory.class);
                    var config = context.getBean(SqlSessionFactory.class).getConfiguration();
                    assertThat(config.getInterceptors()).extracting(Object::getClass)
                            .containsOnlyOnce(MybatisPlusInterceptor.class, MybatisAutoFillInterceptor.class,
                                    MybatisCryptoInterceptor.class, PageInterceptor.class);

                    var db = new JdbcTemplate(context.getBean(DataSource.class));
                    assertThat(context.getBean(DatabaseProbe.class).otherDatabase(db)).isEqualTo("OTHERDB");
                    assertThat(db.queryForObject("select database()", String.class)).isEqualTo("PRIMARYDB");

                    db.execute("create table sys_area(parent_id varchar(20))");
                    db.execute("insert into sys_area values ('a'),('a'),('b')");
                    var groups = context.getBean(SysAreaMapper.class).hasChildren(
                            new QueryWrapper<>().groupBy("parent_id").orderByAsc("parent_id"));
                    assertThat(groups).hasSize(2);
                    assertThat(groups.getFirst().getCount()).isEqualTo(2);

                    db.execute("""
                            create table sys_dict(id varchar(50) primary key, type_code varchar(50),
                              type_name varchar(50), iz_lock varchar(5), remark varchar(100),
                              deleted varchar(1), create_by varchar(50), create_time timestamp,
                              update_by varchar(50), update_time timestamp, version int)
                            """);
                    var mapper = context.getBean(DictMapper.class);
                    for (int i = 1; i <= 5; i++) {
                        var row = new SysDict();
                        row.setTypeCode("row" + i);
                        row.setCreateBy("test");
                        row.setUpdateBy("test");
                        assertThat(mapper.insert(row)).isOne();
                        assertThat(row.getId()).isNotBlank();
                        assertThat(row.getCreateTime()).isNotNull();
                        assertThat(row.getUpdateTime()).isNotNull();
                        assertThat(row.getVersion()).isZero();
                        assertThat(row.getDeleted()).isEqualTo("0");
                    }

                    var page = new Page<>(2, 2);
                    page.pageHelperBegin();
                    List<SysDict> rows;
                    try {
                        rows = mapper.selectList(new QueryWrapper<SysDict>().orderByAsc("type_code"));
                    } finally {
                        page.pageHelperEnd();
                    }
                    assertThat(new PageInfo<>(rows).getTotal()).isEqualTo(5);
                    assertThat(rows).extracting(SysDict::getTypeCode).containsExactly("row3", "row4");
                    var current = rows.getFirst();
                    var stale = mapper.selectById(current.getId());
                    current.setTypeName("current");
                    assertThat(mapper.updateById(current)).isOne();
                    assertThat(current.getVersion()).isOne();
                    stale.setTypeName("stale");
                    assertThat(mapper.updateById(stale)).isZero();

                    var tx = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
                    var updates = context.getBean(DictUpdates.class);
                    var staleModel = updates.get(current.getId());
                    staleModel.setVersion(0);
                    staleModel.setIzManual(true);
                    var conflict = assertThrows(ServiceException.class, () -> tx.executeWithoutResult(status -> {
                        db.update("update sys_dict set type_name='temporary' where id=?", current.getId());
                        updates.update(staleModel);
                    }));
                    assertThat(conflict.getCode()).isEqualTo(CoreMsg.SQL_EXCEPTION_UPDATE_CONFLICT.getCode());
                    assertThat(mapper.selectById(current.getId()).getTypeName()).isEqualTo("current");

                    var legacy = updates.get(current.getId());
                    legacy.setIzManual(true);
                    legacy.setVersion(null);
                    legacy.setTypeName("legacy");
                    tx.executeWithoutResult(status -> {
                        assertThat(updates.update(legacy)).isNotNull();
                        assertThat(mapper.selectById(current.getId()).getTypeName()).isEqualTo("legacy");
                        status.setRollbackOnly();
                    });

                    tx.executeWithoutResult(status -> {
                        mapper.deleteById(current.getId());
                        assertThat(mapper.selectById(current.getId())).isNull();
                        status.setRollbackOnly();
                    });
                    assertThat(mapper.selectById(current.getId()).getTypeName()).isEqualTo("current");
                    assertThat(mapper.deleteById(current.getId())).isOne();
                    assertThat(mapper.selectCount(null)).isEqualTo(4);
                    assertThat(db.queryForObject("select count(*) from sys_dict", Integer.class)).isEqualTo(5);
                });
    }
}
