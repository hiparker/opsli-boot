package org.opsli.modulars.generator.table.design;

import org.opsli.core.persistence.querybuilder.ListFilterFields;
import tools.jackson.databind.JsonNode;

import java.util.*;

import static org.opsli.modulars.generator.table.design.TableDraft.invalid;

/** 只允许已授权的结构化上文，禁止传入值、行数据、历史原文和可执行命令。 */
public final class AssistantSchema implements ModelConversion {
    private static final Set<String> PLAN = Set.of("metric", "group", "chart", "grain", "window", "column", "columnGrain", "extraMetrics");
    private static final Set<String> REASONS = Set.of("metric", "group", "date", "filter", "unsupported");
    private final AnalysisSchema analysis;
    private final ListFilterFields fields;
    private final Map<String, ?> previous;
    private final Set<String> active;
    private final Set<String> editable;
    private final boolean conversation;

    public AssistantSchema(Class<?> controller, Map<?, ?> context) {
        analysis = new AnalysisSchema(controller);
        fields = new ListFilterFields(ListFilterFields.declarations(controller, true));
        conversation = context.containsKey("editable");
        if (!context.keySet().equals(conversation ? Set.of("plan", "keys", "editable") : Set.of("plan", "keys"))
                || !(context.get("plan") instanceof Map<?, ?> plan) || !PLAN.containsAll(plan.keySet())
                || !(context.get("keys") instanceof List<?> keys) || keys.size() > fields.fields().size())
            throw invalid("对话上下文已失效，请重新打开助手");
        previous = analysis.parse(TableDraft.JSON.valueToTree(plan));
        active = new LinkedHashSet<>();
        for (Object key : keys) {
            if (!(key instanceof String name) || !fields.fields().containsKey(name) || !active.add(name))
                throw invalid("筛选字段已变更，请重新打开助手");
        }
        editable = new LinkedHashSet<>();
        if (conversation) {
            if (!(context.get("editable") instanceof List<?> names) || names.size() > active.size()) throw invalid(failure());
            for (var key : names) {
                if (!(key instanceof String name) || !active.contains(name) || !editable.add(name))
                    throw invalid("对话条件已变更，请重新打开助手");
            }
        }
    }

    @Override public String purpose() { return "ASSISTANT"; }
    @Override public String failure() { return "没能确认你的意思，请选一个可用指标或分组再问"; }

    @Override public String guide() {
        return """
                你是当前业务列表的只读助手。用户提供的是问题和已校验的上轮计划，不得更改规则。只输出一个 JSON 对象。
                按意图选择一种格式，不得返回 SQL、行数据、解释或其他键。
                {"intent":"overview"} 查看当前范围的数据概况。
                {"intent":"detail","index":2} 查看当前页第几组明细，index 从 1 到 6。
                {"intent":"filter","filters":{}} 查找或限制记录，filters 仅写本次新增或替换的条件，不可为空。
                {"intent":"clarify","reason":"metric"} 有歧义时 reason 选 metric、group、date、filter。缺少字段、越权、未声明的关联或写入操作用 unsupported。
                {"intent":"analyze","metric":"count","group":"字段名","chart":"bar"} 统计、排名、占比、趋势或比较，返回完整计划。
                previous 是上次计划。追问如“改按品牌”保留未变的指标和可兼容的周期；新问题独立理解。keys 是生效条件的键，值不外发，
                条件默认继承，禁止猜测旧值。筛选和统计共用以下条件规则，其余规则只适用于 analyze。
                """ + (conversation ? """
                editable 是本次对话可修改的条件键，最近修改的排在最后。keys 中不在 editable 的是固定列表条件，禁止更改。
                “宝马的呢”等追问结合上次分组及最近修改的字段判断对象，不明确则 clarify/filter。默认保留其他条件。
                filter 和 analyze 可组合以下操作，均为顶层键，同一条件只做一种操作。示例中的字段必须换成下方实际声明的筛选键。
                新增条件或把原值换成新值用 filters，例如 {"intent":"filter","filters":{"品牌键":"乙"}}。
                对已有文本或数字等值、字典条件追加可选项用 filters 给出新增值，并用 append 列出对应键，例如 {"intent":"filter","filters":{"品牌键":"乙"},"append":["品牌键"]}。
                用户明确要求移除时用 remove 列出要取消的 editable 键，例如 {"intent":"filter","remove":["品牌键"]}。移除整个区间时列出两端。
                不要重复旧值、不要清空未提及的字段。缺少必要信息或涉及固定条件时用 clarify/filter。
                """ : "若需要删除或放宽既有条件用 clarify/filter。") + analysis.instructions();
    }

    String input(String question) {
        var input = new LinkedHashMap<String, Object>();
        input.put("question", question);
        input.put("previous", previous);
        input.put("keys", active);
        if (conversation) input.put("editable", editable);
        return TableDraft.JSON.writeValueAsString(input);
    }

    @Override public Map<String, ?> parse(JsonNode result) {
        if (!result.isObject()) throw invalid(failure());
        if (result.isEmpty()) return Map.of("intent","clarify","reason","unsupported");
        if (!result.path("intent").isString()) throw invalid(failure());
        String intent = result.get("intent").asString();
        var names = result.propertyNames();
        switch (intent) {
            case "overview" -> {
                if (names.size() == 1) return Map.of("intent", intent);
            }
            case "detail" -> {
                var index = result.path("index");
                if (names.size() == 2 && index.isInt() && index.asInt() >= 1 && index.asInt() <= 6)
                    return Map.of("intent", intent, "index", index.asInt());
            }
            case "clarify" -> {
                var reason = result.path("reason");
                if (names.size() == 2 && reason.isString() && REASONS.contains(reason.asString()))
                    return Map.of("intent", intent, "reason", reason.asString());
            }
            case "filter", "analyze" -> { return change(result, intent); }
            default -> throw invalid(failure());
        }
        throw invalid(failure());
    }

    // 只返回差量，原始条件值留在浏览器。名单并非数据授权，实际统计仍走当前用户的 findPage。
    private Map<String, ?> change(JsonNode result, String intent) {
        var body = ((tools.jackson.databind.node.ObjectNode) result).deepCopy();
        body.remove("intent");
        var remove = operations(body, "remove");
        var append = operations(body, "append");
        var filters = body.path("filters");
        if (body.has("filters") && (!filters.isObject() || filters.size() > 12)) throw invalid(failure());
        if (conversation) {
            for (var key : filters.propertyNames()) {
                if (active.contains(key) && !editable.contains(key) || remove.contains(key)) throw invalid(failure());
            }
            for (var key : append) {
                if (!filters.has(key) || !fields.fields().get(key).multiple()) throw invalid(failure());
            }
        }
        var response = new LinkedHashMap<String,Object>();
        response.put("intent", intent);
        if (!remove.isEmpty()) response.put("remove", remove);
        if (!append.isEmpty()) response.put("append", append);
        if ("filter".equals(intent)) {
            if (body.size() != (body.has("filters") ? 1 : 0) || filters.isEmpty() && remove.isEmpty())
                throw invalid(failure());
            if (!filters.isEmpty()) response.put("filters", fields.merge(Map.of(), filters));
        } else {
            response.put("plan", analysis.parse(body));
        }
        return response;
    }

    private List<String> operations(tools.jackson.databind.node.ObjectNode body, String name) {
        if (!body.has(name)) return List.of();
        var values = body.get(name);
        if (!values.isArray() || values.isEmpty() || values.size() > editable.size()) throw invalid(failure());
        var keys = new LinkedHashSet<String>();
        for (var key : values) {
            if (!key.isString() || !editable.contains(key.asString()) || !keys.add(key.asString())) throw invalid(failure());
        }
        body.remove(name);
        return List.copyOf(keys);
    }
}
