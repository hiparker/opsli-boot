package org.opsli.common.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 仅用于已授权的 findPage 列表。每项为 字段:运算符:类型:标题[:字典编号]。 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface AiFilter {
    String[] value();
}
