package org.opsli.core.handler;

import org.junit.jupiter.api.Test;
import org.opsli.common.exception.ServiceException;
import org.opsli.common.exception.TokenException;
import org.opsli.core.msg.CoreMsg;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GlobalExceptionHandlerTest {
    @RestController
    static class FailureController {
        @GetMapping("/conflict")
        void conflict() {
            throw new ServiceException(CoreMsg.SQL_EXCEPTION_UPDATE_CONFLICT);
        }

        @GetMapping("/expired")
        void expired() {
            throw new TokenException(402, "登录已过期");
        }

        @GetMapping("/duplicate")
        void duplicate() throws SQLException {
            throw new SQLIntegrityConstraintViolationException("Duplicate entry 'private-value'");
        }

        @GetMapping("/sql")
        void sql() throws SQLException {
            throw new SQLException("internal-table-name");
        }

        @GetMapping("/missing")
        void missing() throws SQLException {
            throw new SQLException("Field 'type_code' doesn't have a default value");
        }
    }

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new FailureController())
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void versionConflictReachesTheClientAsABusinessError() throws Exception {
        mvc.perform(get("/conflict"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(10107))
                .andExpect(jsonPath("$.msg").value("数据已被修改或删除，请刷新后重试"));
    }

    @Test
    void expiredTokenRetainsClientLogoutCode() throws Exception {
        mvc.perform(get("/expired"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(402))
                .andExpect(jsonPath("$.msg").value("登录已过期"));
    }

    @Test
    void constraintFailureDoesNotReturnTheDuplicateValue() throws Exception {
        mvc.perform(get("/duplicate"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(10105))
                .andExpect(content().string(not(containsString("private-value"))));
    }

    @Test
    void unknownSqlFailureDoesNotExposeDriverDetails() throws Exception {
        mvc.perform(get("/sql"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(10106))
                .andExpect(content().string(not(containsString("internal-table-name"))));
    }

    @Test
    void missingDefaultReportsOnlyTheAffectedField() throws Exception {
        mvc.perform(get("/missing"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(10106))
                .andExpect(jsonPath("$.msg").value("数据异常：type_code 字段没有默认值！"));
    }
}
