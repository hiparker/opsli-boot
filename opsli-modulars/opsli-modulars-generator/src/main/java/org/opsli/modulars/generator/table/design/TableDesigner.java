package org.opsli.modulars.generator.table.design;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static org.opsli.modulars.generator.table.design.TableDraft.*;

/** 离线模式提供可编辑的起始字段。模型模式直接传递需求，不依赖离线规则。 */
@Service
public class TableDesigner {
    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("发票", "invoice"), Map.entry("发票号码", "invoice_no"), Map.entry("发票类型", "invoice_type"),
            Map.entry("购买方名称", "buyer_name"), Map.entry("购买方税号", "buyer_tax_id"), Map.entry("开票日期", "invoice_date"),
            Map.entry("不含税金额", "net_amount"), Map.entry("税额", "tax_amount"), Map.entry("价税合计", "total_amount"),
            Map.entry("开票状态", "invoice_status"), Map.entry("设备", "device"), Map.entry("设备名称", "device_name"), Map.entry("设备编号", "device_code"),
            Map.entry("采购日期", "purchase_date"), Map.entry("采购金额", "purchase_amount"),
            Map.entry("客户", "customer"), Map.entry("客户名称", "customer_name"), Map.entry("客户编号", "customer_code"),
            Map.entry("联系人", "contact"), Map.entry("手机号", "mobile"), Map.entry("手机号码", "mobile"),
            Map.entry("联系电话", "phone"), Map.entry("电话", "phone"), Map.entry("邮箱", "email"),
            Map.entry("行业", "industry"), Map.entry("所属行业", "industry"), Map.entry("跟进状态", "follow_status"),
            Map.entry("跟进时间", "follow_time"), Map.entry("地址", "address"), Map.entry("备注", "remarks"),
            Map.entry("商品", "product"), Map.entry("商品名称", "product_name"), Map.entry("商品编号", "product_code"),
            Map.entry("库存", "stock"), Map.entry("库存数量", "stock_quantity"), Map.entry("单价", "unit_price"),
            Map.entry("价格", "price"), Map.entry("分类", "category"), Map.entry("状态", "status"),
            Map.entry("订单", "sales_order"), Map.entry("订单号", "order_no"), Map.entry("金额", "amount"),
            Map.entry("订单金额", "order_amount"), Map.entry("下单时间", "order_time"), Map.entry("数量", "quantity"),
            Map.entry("名称", "name"), Map.entry("编号", "code"), Map.entry("姓名", "full_name"),
            Map.entry("日期", "business_date"), Map.entry("负责人", "owner_name"), Map.entry("描述", "description"));
    private static final Pattern SEPARATOR = Pattern.compile("包含|包括|需要记录|字段(?:包括|包含|为|有|是)?|具有|含有|[：:]");
    private static final Pattern MULTIPLE = Pattern.compile("主子表|一对多|多对多|关联表|多张表|多表|两张表");
    private final TenantModels model;

    public TableDesigner(TenantModels model) {
        this.model = model;
    }

    public TenantModels.Capabilities capabilities() {
        return model.capabilities();
    }

    public TableDraft generate(String description, String mode) {
        return generate(description, mode, null);
    }

    public TableDraft generate(String description, String mode, Integer version) {
        return generate(description, mode, version, false);
    }

    public TableDraft generate(String description, String mode, Integer version, boolean relations) {
        if (description == null || description.length() > 1000 || description.strip().length() < 2)
            throw invalid("请用 2 至 1000 字描述一个业务模块");
        if (relations) {
            if (("remote".equals(mode) && version != null && version >= 0) || "model".equals(mode))
                return model.design(description.strip(), version, "remote".equals(mode));
            throw invalid("请检查模型配置和版本");
        }
        if (MULTIPLE.matcher(description).find()) throw invalid("本轮仅支持单表，请分别描述每张表");
        if ("remote".equals(mode) && version != null) return model.generateRemote(description.strip(), version);
        if ("model".equals(mode)) return model.generate(description.strip());
        if (!"offline".equals(mode)) throw invalid("请选择有效的解析方式");
        return offline(description.strip());
    }

    public TableDraft revise(String instruction, String mode, int version, Object draft) {
        if (instruction == null || instruction.length() > 1000 || instruction.strip().length() < 2)
            throw invalid("请用 2 至 1000 字说明要修改的字段");
        if (version < 0 || !("model".equals(mode) || "remote".equals(mode)))
            throw invalid("请刷新模型配置后重试");
        return model.revise(instruction.strip(), TableDraft.parse(draft), version, "remote".equals(mode));
    }

    private record Starter(String entity, String columns) {}

    private static final List<Starter> STARTERS = List.of(
            new Starter("发票", "发票号码、发票类型、购买方名称（必填）、购买方税号、开票日期（必填）、不含税金额、税额、价税合计（必填）、开票状态、备注（仅表单）"),
            new Starter("设备", "设备名称、设备编号、采购日期、采购金额、状态"),
            new Starter("客户", "客户名称、联系人、手机号、行业、跟进状态"),
            new Starter("商品", "商品名称、商品编号、价格、库存、分类"),
            new Starter("订单", "订单号、订单金额、下单时间、状态"));

    private static Starter identify(String subject) {
        String text = subject.toLowerCase(java.util.Locale.ROOT);
        Starter best = null;
        int first = Integer.MAX_VALUE;
        for (Starter candidate : STARTERS) {
            for (String term : List.of(candidate.entity, NAMES.get(candidate.entity))) {
                int at = text.indexOf(term);
                if (at >= 0 && at < first) {
                    best = candidate;
                    first = at;
                }
            }
        }
        return best;
    }

    private static TableDraft offline(String text) {
        String[] parts = SEPARATOR.split(text, 2);
        String subject = parts[0].replaceFirst("^(?:请|帮我|我要|我想要?|想要|需要|创建|新建|设计|做|生成|添加|一个|一张|个|\\s)+", "")
                .replaceFirst("[，,。；;\\s]+$", "").replaceFirst("(?:模块|数据表|表|系统|功能)$", "").strip();
        String entity = subject.replaceFirst("管理$", "");
        if (entity.isBlank()) throw invalid("请提供表的业务名称");
        String columns;
        if (parts.length == 2) {
            columns = parts[1];
        } else {
            Starter starter = identify(subject.replace("开票", "发票"));
            if (starter != null) {
                entity = starter.entity;
                subject = entity + "管理";
                columns = starter.columns;
            } else {
                subject = subject.split("[，,。；;！!？?\\n]", 2)[0].strip();
                entity = subject.replaceFirst("管理$", "");
                if (entity.isBlank() || entity.matches("未知|随便|任意|自己设计|你自己设计|业务"))
                    throw invalid("请告诉我你想管理什么，例如开票记录或设备台账");
                columns = "名称、编号、负责人、日期、状态、备注（仅表单）";
            }
        }
        String table = "biz_" + NAMES.getOrDefault(entity, identifier(entity, Integer.toUnsignedString(entity.hashCode(), 36)));
        columns = columns.replaceFirst("^[：:，,\\s]+", "")
                .split("[，,。；;\\n]\\s*(?:支持|可以|需要支持|要求|可按|按|提供|可通过|能按|用于)", 2)[0]
                .replaceFirst("(?:等字段|等信息|字段|等)?[。.]?$", "");
        var fields = new ArrayList<Field>();
        for (String raw : fieldParts(columns)) {
            String part = raw.strip();
            if (part.isEmpty()) continue;
            String label = part.replaceAll("[（(][^（）()]*[）)]", "")
                    .replaceAll("非必填|必填|可选|非空|可查询|可搜索|不查询|仅表单|仅列表", "").strip();
            if (label.matches("主键|租户(?:编号|ID|id)?|创建人|创建时间|修改人|修改时间|删除标识|版本号|密码|权限"))
                throw invalid("请去掉系统维护或权限相关字段");
            String name = NAMES.getOrDefault(label, identifier(label, "field_" + (fields.size() + 1)));
            String type = typeOf(label, part);
            boolean list = !part.contains("仅表单");
            boolean form = !part.contains("仅列表");
            boolean required = !part.contains("非必填") && !part.contains("可选")
                    && (part.contains("必填") || part.contains("非空") || (form && fields.isEmpty()));
            boolean query = list && !part.contains("不查询") && (part.contains("可查询") || part.contains("可搜索")
                    || label.matches(".*(名称|姓名|编号|号码|号|状态|日期|时间|行业|分类)$"));
            String dict = "varchar".equals(type) && label.matches(".*(状态|行业|分类|类型|等级)$") ? name : "";
            fields.add(new Field(name, label, type, required, query, list, form, dict));
        }
        return new TableDraft(table, subject, fields).validate();
    }

    /** 枚举建议和组合标注中的分隔符不能切断字段。 */
    private static List<String> fieldParts(String columns) {
        var result = new ArrayList<String>();
        var part = new StringBuilder();
        boolean annotation = false;
        for (char c : columns.toCharArray()) {
            if (c == '（' || c == '(') {
                if (annotation) throw invalid("字段标注不支持嵌套括号");
                annotation = true;
            } else if (c == '）' || c == ')') {
                if (!annotation) throw invalid("请检查字段标注的括号");
                annotation = false;
            }
            if (!annotation && "、,，;；\n和及".indexOf(c) >= 0) {
                if (c == '及' && !part.isEmpty() && part.charAt(part.length() - 1) == '以')
                    part.setLength(part.length() - 1);
                result.add(part.toString());
                part.setLength(0);
            } else {
                part.append(c);
            }
        }
        if (annotation) throw invalid("请补全字段标注的括号");
        result.add(part.toString());
        return result;
    }

    private static String identifier(String label, String fallback) {
        return label.matches("[a-z][a-z0-9_]*") ? label : fallback;
    }

    private static String typeOf(String label, String part) {
        if (part.contains("长文本")) return "text";
        if (part.contains("短文本")) return "varchar";
        if (part.contains("整数")) return "int";
        if (part.contains("小数")) return "decimal";
        if (part.contains("日期时间") || label.endsWith("时间")) return "datetime";
        if (part.contains("日期") || label.endsWith("生日")) return "date";
        if (label.matches(".*(金额|价格|单价|费用|余额|折扣|税额|合计)$")) return "decimal";
        if (label.matches(".*(数量|库存|人数|年龄|次数)$")) return "int";
        if (label.matches(".*(备注|描述|详情|说明)$")) return "text";
        return "varchar";
    }
}
