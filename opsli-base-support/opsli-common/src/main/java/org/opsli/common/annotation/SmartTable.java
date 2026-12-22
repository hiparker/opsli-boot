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

    /** 统计指标，格式为 字段:sum|avg|min|max|distinct:名称[:附加权限]，不接受 SQL。 */
    String[] metrics() default {};

    /** 为已有指标补充业务用语。固定范围仅支持已声明的等值字段及编码集合。 */
    Meaning[] meanings() default {};

    @Retention(RetentionPolicy.RUNTIME)
    @Target({})
    @interface Meaning {
        String metric();
        String[] aliases() default {};
        String description() default "";
        String field() default "";
        String[] include() default {};
    }

    /** 关联必须由控制器声明。默认按主表分组求子表合计，lookup 按唯一匹配的关联属性统计主记录数。 */
    Relation[] relations() default {};

    @Retention(RetentionPolicy.RUNTIME)
    @Target({})
    @interface Relation {
        String id();
        String label();
        String group();
        String dimension();
        Class<?> service();
        String target();
        String value();
        String permission();
        String description();
        boolean lookup() default false;
    }

    /** 仅明确开启时允许将本声明用于自然语言转换。 */
    boolean ai() default false;
}
