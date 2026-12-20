package org.opsli.common.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 标准分页的组合筛选与分组字段。每项为 字段:运算符:类型:标题[:字典编号]。 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface SmartTable {
    String[] value();

    /** 仅明确开启时允许将本声明用于自然语言转换。 */
    boolean ai() default false;
}
