package org.opsli.modulars.generator.table.design;

import org.opsli.core.utils.TenantDictionary;
import org.opsli.core.utils.TenantDictionary.Option;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

import static org.opsli.modulars.generator.table.design.TableDraft.*;

/** 仅使用已有字典和当前请求，不依赖模型服务。 */
@Service
public class DesignDictionaries {
    private final JdbcTemplate db;

    public DesignDictionaries(JdbcTemplate db) {
        this.db = db;
    }

    public record Match(String code, String name, boolean shared, int rank) {}
    record Create(String code, String name, List<Option> options) {}

    public List<Match> matches(String code, String label, String search) {
        name(code, "字段或字典编号");
        label(label, "字段描述");
        if (!search.isEmpty()) label(search, "搜索内容");
        String keyword = search.isEmpty() ? label : search;
        String alias = label.startsWith("是否") ? "no_yes" : label.endsWith("性别") ? "sex" : "";
        String term = search.isEmpty() ? code : search;
        // 显式搜索只按搜索词查找；自动匹配优先编号、名称和常见别名，再展示相近项。
        // 两张表可能沿用不同 MySQL 排序规则，合并前按连接字符集转换。
        return db.query("""
                SELECT type_code,type_name,shared,
                CASE WHEN type_code=? OR type_code=? THEN 0 WHEN type_name=? THEN 1
                     WHEN type_code=? THEN 2 ELSE 3 END AS match_rank
                FROM (
                    SELECT TRIM(CAST(type_code AS CHAR(120))) AS type_code,
                           TRIM(CAST(type_name AS CHAR(120))) AS type_name,0 AS shared
                    FROM gen_design_dict WHERE tenant_id=?
                    UNION ALL
                    SELECT TRIM(CAST(d.type_code AS CHAR(120))),TRIM(CAST(d.type_name AS CHAR(120))),1 AS shared
                    FROM sys_dict d WHERE d.deleted='0'
                    AND EXISTS (SELECT 1 FROM sys_dict_detail i WHERE i.type_code=d.type_code AND i.deleted='0')
                ) candidates
                WHERE type_code=? OR type_code=? OR type_code=? OR LOCATE(?,type_name)>0
                   OR LOCATE(?,type_code)>0 OR (CHAR_LENGTH(type_name)>=2 AND LOCATE(type_name,?)>0)
                ORDER BY match_rank,shared,type_code LIMIT 12
                """, (r,i) -> new Match(r.getString(1),r.getString(2),r.getBoolean(3),r.getInt(4)),
                term, TenantDictionary.PREFIX + term, keyword, search.isEmpty() ? alias : "",
                TenantDictionary.scope().tenant(), term, TenantDictionary.PREFIX + term,
                search.isEmpty() ? alias : "", keyword, keyword, keyword)
                .stream().filter(m -> usable(m.code())).toList();
    }

    private static boolean usable(String code) {
        try {
            name(code, "字典编号");
            return true;
        } catch (org.opsli.common.exception.ServiceException invalidCode) {
            return false;
        }
    }

    public Match create(Map<String,Object> input) {
        Create data;
        try {
            data = JSON.convertValue(input, Create.class);
        } catch (RuntimeException ex) {
            throw invalid("请核对字典编号、名称及选项格式");
        }
        name(data.code, "字典编号");
        if (data.code.startsWith(TenantDictionary.PREFIX) || data.code.length() > 58)
            throw invalid("请输入不含租户字典前缀的编号，最多 58 位");
        label(data.name, "字典名称");
        checkOptions(data.options);
        var actor = TenantDictionary.scope();
        var code = TenantDictionary.PREFIX + data.code;
        if (db.queryForObject("""
                SELECT COUNT(*) FROM sys_dict WHERE deleted='0' AND (type_code IN (?,?) OR type_name=?)
                """, Integer.class, data.code, code, data.name) != 0)
            throw invalid("共享字典已有相同编号或名称，请复用或更换");
        try {
            db.update("""
                    INSERT INTO gen_design_dict(tenant_id,type_code,type_name,options_json,create_by)
                    VALUES (?,?,?,?,?)
                    """,actor.tenant(),code,data.name,JSON.writeValueAsString(data.options),actor.user());
        } catch (DuplicateKeyException ex) {
            throw invalid("本租户已有相同编号或名称的字典，请重新匹配");
        }
        return new Match(code, data.name, false, 0);
    }
}
