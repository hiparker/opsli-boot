package org.opsli;

import org.junit.jupiter.api.Test;
import org.opsli.api.wrapper.system.user.UserModel;
import org.opsli.core.utils.UserUtil;
import org.opsli.modulars.system.user.mapper.UserMapper;
import org.opsli.modulars.system.user.service.impl.UserServiceImpl;
import org.opsli.modulars.system.user.web.UserRestController;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

class UserProfileNamesTest {
    @Test
    void namesFollowTheEffectiveAccountAndItsExplicitMemberships() {
        PersistenceCompatibilityTest.persistenceContext().run(context -> {
            var db = new JdbcTemplate(context.getBean(DataSource.class));
            db.execute("create table sys_user(id bigint primary key, tenant_id bigint, iz_tenant_admin char, deleted char)");
            db.execute("create table sys_role(id bigint primary key, tenant_id bigint, role_name varchar, label char, deleted char)");
            db.execute("create table sys_org(id bigint primary key, tenant_id bigint, org_name varchar, deleted char)");
            db.execute("create table sys_user_role_ref(user_id bigint, role_id bigint, iz_def char)");
            db.execute("create table sys_user_org_ref(user_id bigint, org_id bigint, iz_def char)");
            db.execute("insert into sys_user values(1,10,'1','0'),(2,10,'0','0'),(3,20,'0','0')");
            db.execute("""
                    insert into sys_role values(1,0,'默认租户角色','1','0'),(2,10,' 审核员 ','1','0'),
                    (3,20,'外部角色','1','0'),(4,10,'已删','1','1'),(5,10,'   ','1','0'),(6,0,'平台角色','0','0')
                    """);
            db.execute("""
                    insert into sys_user_role_ref values(1,1,'1'),(1,6,'0'),(2,1,'0'),(2,2,'1'),
                    (2,3,'0'),(2,4,'0'),(2,5,'0'),(3,3,'1'),(1,2,'0')
                    """);
            db.execute("""
                    insert into sys_org values(1,10,'一组','0'),(2,10,' 总部 ','0'),(3,20,'其他租户','0'),
                    (4,10,'已删','1'),(5,10,' ','0')
                    """);
            db.execute("""
                    insert into sys_user_org_ref values(2,1,'0'),(2,2,'1'),(2,2,'0'),(2,3,'0'),(2,4,'0'),(2,5,'0')
                    """);
            var controller = new UserRestController();
            var service = new UserServiceImpl(context.getBean(UserMapper.class), null, null, null);
            ReflectionTestUtils.setField(controller, "IService", service);
            try (var users = mockStatic(UserUtil.class)) {
                var effective = new UserModel();
                users.when(UserUtil::getUser).thenReturn(effective);
                effective.setId("1");
                var admin = controller.getProfileNames().getData();
                assertThat(admin.roleNames()).containsExactly("默认租户角色", "审核员");
                assertThat(admin.orgNames()).isEmpty();

                effective.setId("2");
                var member = controller.getProfileNames().getData();
                assertThat(member.roleNames()).containsExactly("审核员");
                assertThat(member.orgNames()).containsExactly("总部", "一组");
            }
        });
    }
}
