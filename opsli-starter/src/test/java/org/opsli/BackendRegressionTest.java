package org.opsli;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.junit.jupiter.api.Test;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.session.SqlSessionFactory;
import java.sql.Connection;
import java.util.stream.IntStream;
import org.opsli.api.wrapper.system.menu.MenuModel;
import org.opsli.modulars.system.dict.mapper.DictDetailMapper;
import org.opsli.modulars.system.dict.mapper.DictMapper;
import org.opsli.modulars.system.dict.service.impl.DictDetailServiceImpl;
import org.opsli.modulars.system.dict.service.impl.DictServiceImpl;
import org.opsli.modulars.system.options.service.impl.SysOptionsServiceImpl;
import org.opsli.modulars.system.options.entity.SysOptions;
import java.util.Map;
import org.opsli.modulars.system.role.mapper.RoleMenuRefMapper;
import org.opsli.modulars.system.role.service.impl.RoleMenuRefServiceImpl;
import org.opsli.modulars.system.menu.mapper.MenuMapper;
import org.opsli.modulars.system.menu.service.impl.MenuServiceImpl;
import org.opsli.modulars.generator.column.mapper.GenTableColumnMapper;
import org.opsli.modulars.generator.column.service.impl.GenTableColumnServiceImpl;
import org.opsli.modulars.generator.column.wrapper.GenTableColumnModel;
import org.opsli.plugins.generator.exception.GeneratorException;
import java.util.List;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.base.entity.BaseEntity;
import org.opsli.modulars.system.org.entity.SysOrg;
import org.opsli.modulars.system.org.mapper.SysOrgMapper;
import org.opsli.modulars.system.org.service.impl.SysOrgServiceImpl;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.*;

class BackendRegressionTest {
    @Intercepts(@Signature(type = StatementHandler.class, method = "prepare",
            args = {Connection.class, Integer.class}))
    static class SqlCounter implements Interceptor {
        int total;
        int selects;

        @Override public Object intercept(Invocation call) throws Throwable {
            total++;
            var sql = ((StatementHandler) call.getTarget()).getBoundSql().getSql().stripLeading();
            if (sql.regionMatches(true, 0, "select", 0, 6)) {
                selects++;
            }
            return call.proceed();
        }
    }

    static class Details extends DictDetailServiceImpl {
        List<String> invalidated = List.of();
        Details(DictDetailMapper mapper) { baseMapper = mapper; }
        @Override protected void clearCache(List<String> codes) { invalidated = codes; }
    }

    @Test
    void dictionaryNameOnlyEditLeavesDetailVersionsAlone() {
        PersistenceCompatibilityTest.persistenceContext().run(context -> {
            var db = new JdbcTemplate(context.getBean(DataSource.class));
            db.execute("""
                    create table sys_dict(id varchar primary key,type_code varchar,type_name varchar,
                      iz_lock varchar,remark varchar,deleted char(1) default '0',version int default 0,
                      create_by varchar,update_by varchar,create_time timestamp,update_time timestamp)
                    """);
            db.execute("""
                    create table sys_dict_detail(id varchar primary key,type_id varchar,type_code varchar,
                      deleted char(1) default '0',version int default 0)
                    """);
            db.execute("insert into sys_dict(id,type_code) values ('1','old')");
            db.execute("insert into sys_dict_detail(id,type_id,type_code) values ('2','1','old'),('3','1','old')");
            var details = new Details(context.getBean(DictDetailMapper.class));
            var service = new DictServiceImpl();
            ReflectionTestUtils.setField(service, "baseMapper", context.getBean(DictMapper.class));
            ReflectionTestUtils.setField(service, "iDictDetailService", details);
            var model = service.get("1");
            model.setTypeName("name");
            service.update(model);
            assertThat(details.invalidated).isEmpty();
            assertThat(db.queryForObject("select sum(version) from sys_dict_detail", Integer.class)).isZero();
            var rename = service.get("1");
            rename.setTypeCode("new");
            service.update(rename);
            assertThat(details.invalidated).containsExactly("old", "new");
            assertThat(db.queryForObject("select count(*) from sys_dict_detail where type_code='new' and version=1",
                    Integer.class)).isEqualTo(2);
        });
    }

    @Test
    void unknownOptionsAreRejectedBeforeAnyWrites() {
        var options = new SysOptionsServiceImpl() {
            @Override public List<SysOptions> findList(QueryWrapper<SysOptions> query) {
                var known = new SysOptions();
                known.setOptionCode("known");
                return List.of(known);
            }
        };
        assertThatThrownBy(() -> options.updateOptions(Map.of("known","1","missing","2")))
                .isInstanceOf(ServiceException.class).hasMessageContaining("missing");
    }

    static class Permissions extends RoleMenuRefServiceImpl {
        int invalidations;
        Permissions(RoleMenuRefMapper mapper) { baseMapper = mapper; }
        @Override protected void clearCache(String id) { invalidations++; }
    }

    @Test
    void bothRoleVersionsTreatOnlyExplicitEmptyArraysAsClear() {
        PersistenceCompatibilityTest.persistenceContext().run(context -> {
            var db = new JdbcTemplate(context.getBean(DataSource.class));
            db.execute("create table sys_role_menu_ref(id varchar primary key,role_id varchar,menu_id varchar)");
            var service = new Permissions(context.getBean(RoleMenuRefMapper.class));
            assertThat(service.setPerms("1", new String[]{"2","2"})).isTrue();
            assertThatThrownBy(() -> service.setPermsV2("1", null)).isInstanceOf(ServiceException.class);
            assertThatThrownBy(() -> service.setPerms("1", new String[]{" "})).isInstanceOf(ServiceException.class);
            assertThat(db.queryForList("select menu_id from sys_role_menu_ref", String.class)).containsExactly("2");
            assertThat(service.setPerms("1", new String[0])).isTrue();
            assertThat(service.setPerms("1", new String[0])).isTrue();
            assertThat(db.queryForObject("select count(*) from sys_role_menu_ref", Integer.class)).isZero();
            assertThat(service.setPermsV2("1", new String[]{"3"})).isTrue();
            assertThat(service.setPermsV2("1", new String[0])).isTrue();
            assertThat(db.queryForObject("select count(*) from sys_role_menu_ref", Integer.class)).isZero();
            assertThat(service.invalidations).isEqualTo(5);
        });
    }

    static class Menus extends MenuServiceImpl {
        Menus(MenuMapper mapper) { baseMapper = mapper; }
        @Override protected void clearCache(List<MenuModel> menus) {}
    }

    @Test
    void menuMoveChangesOnlyWholePathSegments() {
        PersistenceCompatibilityTest.persistenceContext().run(context -> {
            var db = new JdbcTemplate(context.getBean(DataSource.class));
            db.execute("""
                    create table sys_menu(id varchar primary key,parent_id varchar,parent_ids varchar,
                      permissions varchar,menu_name varchar,icon varchar,type varchar,url varchar,
                      component varchar,redirect varchar,sort_no int,hidden char(1),always_show char(1),
                      label varchar,deleted char(1) default '0',version int default 0,
                      create_by varchar,update_by varchar,create_time timestamp,update_time timestamp)
                    """);
            db.execute("""
                    insert into sys_menu(id,parent_id,parent_ids,label) values
                    ('1','0','0,1','a'),('10','0','0,10','a'),('11','10','0,10,11','a'),
                    ('2','1','0,1,2','a'),('3','2','0,1,2,3','a'),('4','0','0,4','b')
                    """);
            var service = new Menus(context.getBean(MenuMapper.class));
            var node = service.get("1");
            node.setParentId("3");
            assertThatThrownBy(() -> service.update(node)).isInstanceOf(ServiceException.class);
            node.setParentId("4");
            service.update(node);
            assertThat(db.queryForList("select concat(parent_ids,':',label) from sys_menu order by id",String.class))
                    .containsExactly("0,4,1:b", "0,10:a", "0,10,11:a", "0,4,1,2:b", "0,4,1,2,3:b", "0,4:b");
        });
    }

    private GenTableColumnModel field(String name) {
        var model = new GenTableColumnModel();
        model.setTableId("1");
        model.setFieldName(name);
        model.setFieldType("varchar");
        model.setFieldComments("test");
        model.setJavaType("String");
        model.setSort(1);
        model.setIzManual(true).setCreateBy("1").setUpdateBy("1");
        return model;
    }

    @Test
    void generatorChecksIncomingBatchAndStoredNames() {
        PersistenceCompatibilityTest.persistenceContext().run(context -> {
            var db = new JdbcTemplate(context.getBean(DataSource.class));
            db.execute("""
                    create table gen_table_column(id varchar primary key,table_id varchar,field_name varchar,
                      field_type varchar,field_comments varchar,java_type varchar,sort int,version int,
                      create_by varchar,update_by varchar,create_time timestamp,update_time timestamp)
                    """);
            var service = new GenTableColumnServiceImpl();
            ReflectionTestUtils.setField(service, "baseMapper", context.getBean(GenTableColumnMapper.class));
            assertThatThrownBy(() -> service.insertBatch(List.of(field("total"),field("TOTAL"))))
                    .isInstanceOf(GeneratorException.class);
            assertThat(service.insertBatch(List.of(field("total"),field("name")))).isTrue();
            assertThatThrownBy(() -> service.insertBatch(List.of(field("price"),field("name"))))
                    .isInstanceOf(GeneratorException.class);
            assertThat(db.queryForObject("select count(*) from gen_table_column", Integer.class)).isEqualTo(2);
            var sql = new SqlCounter();
            context.getBean(SqlSessionFactory.class).getConfiguration().addInterceptor(sql);
            assertThat(service.insertBatch(IntStream.range(0, 100).mapToObj(i -> field("f" + i)).toList())).isTrue();
            assertThat(sql.selects).isOne();
        });
    }

    // 固定为单租户，保留实际服务、SQL 和逻辑删除插件
    static class Organizations extends SysOrgServiceImpl {
        Organizations(SysOrgMapper mapper) {
            baseMapper = mapper;
            ReflectionTestUtils.setField(this, "mapper", mapper);
        }

        @Override public Class<SysOrg> getEntityClass() { return SysOrg.class; }

        @Override
        protected <Q extends BaseEntity> QueryWrapper<Q> addHandler(Class<Q> type, QueryWrapper<Q> query) {
            return query.eq("tenant_id", "1");
        }
    }

    @Test
    void organizationDeletionValidatesEntireTreeBeforeWriting() {
        PersistenceCompatibilityTest.persistenceContext().run(context -> {
            var db = new JdbcTemplate(context.getBean(DataSource.class));
            db.execute("""
                    create table sys_org(id varchar primary key, parent_id varchar, parent_ids varchar,
                      org_ids varchar, org_code varchar, org_name varchar, sort_no int, remark varchar,
                      tenant_id varchar, deleted char(1) default '0', version int, create_by varchar,
                      update_by varchar, create_time timestamp, update_time timestamp)
                    """);
            db.execute("create table sys_user(id varchar primary key, deleted char(1))");
            db.execute("create table sys_user_org_ref(user_id varchar, org_id varchar)");
            db.execute("insert into sys_user values ('7','0')");
            db.execute("insert into sys_user_org_ref values ('7','3')");
            db.execute("""
                    insert into sys_org(id,parent_id,tenant_id) values
                    ('1','0','1'),('2','1','1'),('3','2','1'),('4','0','1'),('5','0','2')
                    """);
            var service = new Organizations(context.getBean(SysOrgMapper.class));
            var tx = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
            tx.executeWithoutResult(status -> {
                assertThatThrownBy(() -> service.delete("1")).isInstanceOf(ServiceException.class);
                assertThatThrownBy(() -> service.deleteAll(new String[]{"4","1"})).isInstanceOf(ServiceException.class);
                assertThat(db.queryForObject("select count(*) from sys_org where deleted='1'", Integer.class)).isZero();
                db.update("delete from sys_user_org_ref");
                db.update("insert into sys_org(id,parent_id,tenant_id) values ('6','4','2')");
                assertThatThrownBy(() -> service.delete("4")).isInstanceOf(ServiceException.class);
                assertThat(service.deleteAll(new String[]{"1","2","1"})).isTrue();
                assertThat(db.queryForList("select id from sys_org where deleted='0' order by id", String.class))
                        .containsExactly("4", "5", "6");
            });

            db.execute("insert into sys_org(id,parent_id,tenant_id) values ('100','0','1')");
            db.execute("insert into sys_org(id,parent_id,tenant_id) select x,'100','1' from system_range(101,200)");
            var sql = new SqlCounter();
            context.getBean(SqlSessionFactory.class).getConfiguration().addInterceptor(sql);
            tx.executeWithoutResult(status -> assertThat(service.delete("100")).isTrue());
            assertThat(sql.total).isEqualTo(7);
            assertThat(db.queryForObject("select count(*) from sys_org where parent_id='100' and deleted='1'",
                    Integer.class)).isEqualTo(100);
        });
    }
}
