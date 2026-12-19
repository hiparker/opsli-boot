package org.opsli.common.annotation;

import java.lang.annotation.*;

/** 仅开放主表可编辑的业务字段，权限沿用该控制器的 importExcel。 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface SmartImport {
    String[] value();
}
