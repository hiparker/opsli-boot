package org.opsli;

import org.junit.jupiter.api.Test;
import org.opsli.api.wrapper.system.user.UserModel;
import org.opsli.core.utils.UserUtil;
import org.opsli.modulars.system.logs.mapper.OperationLogMapper;
import org.opsli.modulars.system.logs.service.impl.OperationLogServiceImpl;
import org.opsli.modulars.system.logs.web.OperationLogRestController;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.util.ReflectionTestUtils;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

class WorkbenchActivityTest {
    @Test
    void recentRequiresReadPermission() throws Exception {
        assertThat(OperationLogRestController.class.getMethod("recent")
                .getAnnotation(PreAuthorize.class).value()).isEqualTo("hasAuthority('system_op_logs_select')");
    }

    @Test
    void recentProjectsOnlyDisplayColumnsAndLimitsWithinTenant() {
        PersistenceCompatibilityTest.persistenceContext().run(context -> {
            var db = new JdbcTemplate(context.getBean(DataSource.class));
            // 故意不建 args、return_value 等列，避免回退成读取整条日志
            db.execute("""
                    create table operation_log(id bigint primary key, description varchar, operation_type varchar,
                       username varchar, real_name varchar, create_time timestamp, tenant_id bigint)
                    """);
            for (int i = 1; i <= 7; i++) {
                db.update("insert into operation_log values (?, '修改角色', 'update', 'tester', ?, ?, ?)",
                        i, i == 5 ? " " : "测试用户", i == 2 ? "2026-12-15 18:00:00" : "2026-12-15 16:00:00",
                        i == 7 ? 42 : 41);
            }
            var service = new OperationLogServiceImpl();
            ReflectionTestUtils.setField(service, "baseMapper", context.getBean(OperationLogMapper.class));
            var controller = new OperationLogRestController();
            ReflectionTestUtils.setField(controller, "IService", service);
            try (var users = mockStatic(UserUtil.class)) {
                var user = new UserModel();
                user.setTenantId("41");
                users.when(UserUtil::getUser).thenReturn(user);
                var rows = controller.recent().getData();
                assertThat(rows).extracting("id").containsExactly("2", "6", "5", "4", "3");
                assertThat(rows.getFirst().operator()).isEqualTo("测试用户");
                assertThat(rows.get(2).operator()).isEqualTo("tester");
                assertThat(rows.getFirst().operationType()).isEqualTo("update");
                user.setTenantId("43");
                assertThat(controller.recent().getData()).isEmpty();
            }
        });
    }
}
