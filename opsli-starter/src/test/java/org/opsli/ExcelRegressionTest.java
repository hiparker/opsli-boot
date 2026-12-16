package org.opsli;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.support.ExcelTypeEnum;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.opsli.api.base.warpper.ApiWrapper;
import org.opsli.core.base.service.impl.CrudServiceImpl;
import org.opsli.modulars.system.dict.mapper.DictMapper;
import com.alibaba.excel.annotation.ExcelProperty;
import org.opsli.api.wrapper.system.options.OptionsModel;
import org.opsli.api.wrapper.system.role.RoleModel;
import org.opsli.api.wrapper.system.user.UserImportModel;
import org.opsli.api.wrapper.system.user.UserModel;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.autoconfigure.properties.GlobalProperties;
import org.opsli.core.base.controller.BaseRestController;
import org.opsli.core.utils.ExcelUtil;
import org.opsli.modulars.system.dict.entity.SysDict;
import org.opsli.modulars.system.user.entity.SysUser;
import org.opsli.modulars.system.user.mapper.UserMapper;
import org.opsli.modulars.system.user.service.impl.UserServiceImpl;
import org.opsli.modulars.system.user.web.UserRestController;
import org.opsli.plugins.excel.exception.ExcelPluginException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

import javax.sql.DataSource;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.*;

class ExcelRegressionTest {
    static MockMultipartFile workbook(Class<?> type, List<?> records) {
        var bytes = new ByteArrayOutputStream();
        EasyExcel.write(bytes, type).sheet("sheet").doWrite(records);
        return new MockMultipartFile("file", "rows.xlsx", null, bytes.toByteArray());
    }

    static class Users extends UserServiceImpl {
        Users(UserMapper mapper) {
            super(mapper, null, null, new BCryptPasswordEncoder(4));
            baseMapper = mapper;
        }
        @Override public Class<SysUser> getEntityClass() { return SysUser.class; }
        @Override public boolean uniqueVerificationByNo(UserModel model) {
            return count(new QueryWrapper<SysUser>().eq("no", model.getNo())) == 0;
        }
        @Override protected OptionsModel defaultRoleOption() { return null; }
    }

    static class UserUpload extends UserRestController {
        void upload(MockMultipartFile file) {
            var actor = new UserModel();
            actor.setId("1");
            importFile(file, importType(), actor, new Date());
        }
    }

    @Test
    void importAddsLoginColumnAndCreatesDisabledUsersWithDistinctHashes() {
        PersistenceCompatibilityTest.persistenceContext().run(context -> {
            var db = new JdbcTemplate(context.getBean(DataSource.class));
            db.execute("""
                    create table sys_user(id varchar primary key, username varchar not null, password varchar not null,
                      password_level varchar, enable varchar not null, real_name varchar not null, no varchar not null,
                      mobile varchar,email varchar,iz_exist_org varchar,deleted char(1),version int,tenant_id varchar,
                      create_by varchar,update_by varchar,create_time timestamp,update_time timestamp)
                    """);
            var controller = new UserUpload();
            ReflectionTestUtils.setField(controller, "IService", new Users(context.getBean(UserMapper.class)));
            ReflectionTestUtils.setField(controller, "transactionManager", context.getBean(PlatformTransactionManager.class));
            var users = new ArrayList<UserImportModel>();
            for (int i = 0; i < 2; i++) {
                var row = new UserImportModel();
                row.setLoginName("test" + i);
                row.setNo("no" + i);
                row.setMobile("1380000000" + i);
                row.setEmail("test" + i + "@example.org");
                row.setRealName("测试用户");
                users.add(row);
            }
            var sheet = workbook(UserImportModel.class, users);
            controller.upload(sheet);
            assertThat(db.queryForList("select username from sys_user where enable='0' order by username",String.class))
                    .containsExactly("test0","test1");
            assertThat(db.queryForObject("select count(distinct password) from sys_user", Integer.class)).isEqualTo(2);
            assertThatThrownBy(() -> controller.upload(sheet)).isInstanceOf(ServiceException.class).hasMessageContaining("第 2 行");
            assertThatThrownBy(() -> controller.upload(workbook(UserModel.class, users)))
                    .isInstanceOf(ServiceException.class);
        });
    }

    @Test
    void headersKeepPasswordOutAndDistinguishRoleColumns() throws Exception {
        for (Class<?> type : List.of(UserImportModel.class, UserModel.class, RoleModel.class)) {
            var response = new MockHttpServletResponse();
            ExcelUtil.getInstance().writeExcel(response, null, "template", "sheet", type, ExcelTypeEnum.XLSX);
            try (var book = new XSSFWorkbook(new ByteArrayInputStream(response.getContentAsByteArray()))) {
                var headers = new ArrayList<String>();
                book.getSheetAt(0).getRow(0).forEach(cell -> headers.add(cell.getStringCellValue()));
                assertThat(headers).noneMatch(h -> h.contains("密码"));
                if (type == UserImportModel.class) {
                    assertThat(headers).containsExactly("真实姓名","手机","邮箱","工号","备注","签名","登录账户");
                } else if (type == UserModel.class) {
                    assertThat(headers).doesNotContain("登录账户");
                } else {
                    assertThat(headers).startsWith("角色编码", "角色名称");
                }
            }
        }
    }

    public static class Row extends ApiWrapper {
        @ExcelProperty("编号")
        private String typeCode;
        public String getTypeCode() { return typeCode; }
        public void setTypeCode(String typeCode) { this.typeCode = typeCode; }
    }

    static class RowService extends CrudServiceImpl<DictMapper, SysDict, Row> {}

    static class Transfer extends BaseRestController<SysDict, Row, RowService> {
        int batches;
        Transfer(RowService service) {
            IService = service;
            globalProperties = new GlobalProperties();
            globalProperties.setExcel(new GlobalProperties.Excel());
        }

        @Override protected void saveImportBatch(List<Row> rows, List<Integer> rowNumbers) {
            if (++batches == 2) {
                throw new ServiceException(10303, "second batch");
            }
            super.saveImportBatch(rows, rowNumbers);
        }

        void upload(MockMultipartFile file) {
            var actor = new UserModel();
            actor.setId("1");
            importFile(file, importType(), actor, new Date());
        }

        void download(int limit, Consumer<List<Row>> write) {
            globalProperties.getExcel().setExportMaxCount(limit);
            exportRows(Map.of(), write);
        }
    }

    @Test
    void secondBatchFailureRollsBackFirstAndExportsHaveStablePages() {
        PersistenceCompatibilityTest.persistenceContext().withUserConfiguration(RowService.class).run(context -> {
            var db = new JdbcTemplate(context.getBean(DataSource.class));
            db.execute("""
                    create table sys_dict(id bigint primary key,type_code varchar,type_name varchar,
                      iz_lock varchar,remark varchar,deleted char(1) default '0',create_by varchar,
                      create_time timestamp,update_by varchar,update_time timestamp,version int)
                    """);
            var transfer = new Transfer(context.getBean(RowService.class));
            ReflectionTestUtils.setField(transfer, "transactionManager", context.getBean(PlatformTransactionManager.class));
            ReflectionTestUtils.setField(transfer, "sqlSession", context.getBean(SqlSessionTemplate.class));
            var records = new ArrayList<Row>();
            for (int i = 0; i < 2001; i++) {
                var row = new Row();
                row.setTypeCode("code" + i);
                records.add(row);
            }
            var sheet = workbook(Row.class, records);
            assertThatThrownBy(() -> transfer.upload(sheet)).hasMessageContaining("second batch");
            assertThat(transfer.batches).isEqualTo(2);
            assertThat(db.queryForObject("select count(*) from sys_dict", Integer.class)).isZero();
            db.execute("insert into sys_dict(id,type_code) select x, concat('row',x) from system_range(1,2001)");
            var codes = new ArrayList<String>();
            var sizes = new ArrayList<Integer>();
            transfer.download(2001, rows -> {
                sizes.add(rows.size());
                rows.forEach(row -> codes.add(row.getTypeCode()));
            });
            assertThat(sizes).containsExactly(1000,1000,1);
            assertThat(codes).hasSize(2001).doesNotHaveDuplicates().startsWith("row1").endsWith("row2001");
            assertThatThrownBy(() -> transfer.download(2000, rows -> {})).isInstanceOf(ExcelPluginException.class);
        });
    }
}
