package org.opsli.api.wrapper.system.user;

import com.alibaba.excel.annotation.ExcelProperty;
import lombok.Getter;
import lombok.Setter;

/** 保留原有六列顺序，仅导入模板追加登录账户，密码由服务端生成 */
@Getter
@Setter
public class UserImportModel extends UserModel {
    @ExcelProperty(value = "登录账户", index = 6)
    private String loginName;
}
