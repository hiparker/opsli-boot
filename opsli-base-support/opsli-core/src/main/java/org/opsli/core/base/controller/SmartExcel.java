package org.opsli.core.base.controller;

import com.alibaba.excel.annotation.ExcelProperty;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.opsli.api.base.warpper.ApiWrapper;
import org.opsli.common.annotation.validator.Validator;
import org.opsli.common.enums.ValidatorType;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.utils.DictUtil;
import org.opsli.core.utils.UserUtil;
import org.opsli.core.utils.ValidatorUtil;
import org.opsli.plugins.excel.annotation.ExcelInfo;
import org.springframework.web.multipart.MultipartFile;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.*;

import static org.opsli.core.base.controller.ImportSheet.invalid;

/** 预检和提交共享同一个转换器，只有提交阶段允许向原控制器分批写入。 */
public final class SmartExcel<E extends ApiWrapper> {
    public record Column(String key, String label, boolean required, String kind) {}
    public record Issue(int row, int column, String field, String message) {}
    public record Sample(int row, List<String> values) {}
    public record Preview(int total, int invalidRows, List<Sample> samples, List<Issue> issues) {}
    private record Binding(Field field, Column column, Map<String,String> options) {}
    private static final tools.jackson.databind.json.JsonMapper JSON = tools.jackson.databind.json.JsonMapper.builder().build();
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);
    private final BaseRestController<?, E, ?> controller;
    private final Class<? extends E> type;
    private final Map<String,Binding> bindings = new LinkedHashMap<>();

    public SmartExcel(BaseRestController<?, E, ?> controller, String[] keys) {
        this.controller = controller;
        type = controller.importType();
        try {
            for (String key : keys) {
                if (!key.matches("[A-Za-z][A-Za-z0-9_]{0,63}") || key.replace("_","").matches(
                        "(?i)id|version|deleted|delected|createBy|updateBy|createTime|updateTime|orgIds?|ts|izManual|encryptData|.*(tenant|password|passwd|token|secret|apiKey|privateKey|credential|salt).*"))
                    throw invalid("禁止导入系统字段");
                var field = type.getDeclaredField(key);
                var property = field.getAnnotation(ExcelProperty.class);
                if (property == null || property.value().length == 0 || !field.trySetAccessible())
                    throw invalid("缺少导入字段定义");
                var validator = field.getAnnotation(Validator.class);
                boolean required = validator != null && Arrays.asList(validator.value()).contains(ValidatorType.IS_NOT_NULL);
                var info = field.getAnnotation(ExcelInfo.class);
                String dict = info == null ? "" : info.dictType();
                var options = new TreeMap<String,String>();
                if (!dict.isBlank()) {
                    var entries = DictUtil.getDictList(dict);
                    if (entries != null) for (var item : entries) {
                        options.merge(item.getDictName(), item.getDictValue(), (a,b) -> a.equals(b) ? a : "");
                        options.merge(item.getDictValue(), item.getDictValue(), (a,b) -> a.equals(b) ? a : "");
                    }
                }
                String kind = !dict.isBlank() ? "字典" : switch (field.getType().getSimpleName()) {
                    case "String" -> "文本";
                    case "Date" -> field.isAnnotationPresent(JsonFormat.class)
                            && field.getAnnotation(JsonFormat.class).pattern().equals("yyyy-MM-dd") ? "日期" : "日期时间";
                    case "Integer", "Long", "Short" -> "整数";
                    case "Double", "Float", "BigDecimal" -> "数字";
                    case "Boolean" -> "布尔";
                    default -> throw invalid("字段类型不支持智能导入");
                };
                var column = new Column(key, property.value()[0], required, kind);
                if (bindings.put(key, new Binding(field, column, options)) != null) throw invalid("字段重复");
            }
        } catch (NoSuchFieldException ex) {
            throw invalid("导入配置与模型不一致");
        }
        if (bindings.isEmpty() || bindings.size() > 64) throw invalid("导入字段数量不正确");
    }

    public List<Column> columns() {
        return bindings.values().stream().map(Binding::column).toList();
    }

    public List<?> schema() {
        return bindings.values().stream().map(b -> List.of(b.column, b.options, b.field.getType().getName(),
                Arrays.toString(b.field.getDeclaredAnnotations()))).toList();
    }

    public void check(List<String> headers, List<String> mapping, boolean complete) {
        if (headers.size() != mapping.size()) throw invalid("表头与映射列数不符");
        var selected = new HashSet<String>();
        for (var key : mapping) {
            if (key.isEmpty()) continue;
            if (!bindings.containsKey(key) || !selected.add(key)) throw invalid("字段不可导入或已被重复选择");
        }
        if (!complete) return;
        if (selected.isEmpty()) throw invalid("至少选择一个导入字段");
        for (var c : columns()) if (c.required && !selected.contains(c.key)) throw invalid("请匹配必填字段「" + c.label + "」");
    }

    private static Date dateValue(String value, boolean dateOnly) {
        if (value.indexOf('T') >= 0) {
            var parsed = DateTimeFormatter.ISO_DATE_TIME.parseBest(value, OffsetDateTime::from, LocalDateTime::from);
            var time = LocalDateTime.from(parsed);
            if (dateOnly) {
                // 纯日期按原日历日处理，不让导出工具附加的时区造成跨日。
                if (!time.toLocalTime().equals(LocalTime.MIDNIGHT)) throw invalid("日期字段不能包含非零时间");
                return Date.from(time.toLocalDate().atStartOfDay(ZONE).toInstant());
            }
            if (time.getNano() != 0) throw invalid("日期时间仅支持到秒，请先处理小数秒");
            return Date.from(parsed instanceof OffsetDateTime offset
                    ? offset.toInstant() : time.atZone(ZONE).toInstant());
        }
        String text = value.replace('/', '-');
        if (!dateOnly) return Date.from(LocalDateTime.parse(text, TIME).atZone(ZONE).toInstant());
        if (text.length() == 19 && text.endsWith(" 00:00:00")) text = text.substring(0, 10);
        return Date.from(LocalDate.parse(text).atStartOfDay(ZONE).toInstant());
    }

    private static Object convert(Binding binding, String value) {
        if (value.isEmpty()) {
            if (binding.column.required) throw invalid("必填项不能为空");
            return null;
        }
        if ("字典".equals(binding.column.kind)) {
            value = binding.options.get(value);
            if (value == null || value.isBlank()) throw invalid("字典选项不存在或不唯一");
        }
        try {
            if (binding.field.getType() == Date.class) {
                return dateValue(value, "日期".equals(binding.column.kind));
            }
            if (binding.field.getType() == String.class) return value;
            if (binding.field.getType() == Boolean.class) return switch (value.toLowerCase(Locale.ROOT)) {
                case "是", "true", "1" -> true;
                case "否", "false", "0" -> false;
                default -> throw invalid("请选择是或否");
            };
            if (!value.matches("[+-]?\\d{1,38}(\\.\\d{1,20})?")) throw invalid("数字格式错误");
            BigDecimal number = new BigDecimal(value);
            return switch (binding.field.getType().getSimpleName()) {
                case "Integer" -> number.intValueExact();
                case "Long" -> number.longValueExact();
                case "Short" -> number.shortValueExact();
                case "Float" -> number.floatValue();
                case "Double" -> number.doubleValue();
                default -> number.stripTrailingZeros();
            };
        } catch (DateTimeException | ArithmeticException ex) {
            throw invalid(binding.column.kind + "格式或范围错误");
        }
    }

    private static String display(Object value, Column column) {
        if (value == null) return "";
        if (value instanceof Date date) {
            var time = date.toInstant().atZone(ZONE);
            return "日期".equals(column.kind) ? time.toLocalDate().toString() : TIME.format(time);
        }
        return value instanceof BigDecimal n ? n.toPlainString() : value.toString();
    }

    public Preview scan(MultipartFile file, List<String> headers, List<String> mapping, boolean write) {
        check(headers, mapping, true);
        var batch = new ArrayList<E>();
        var numbers = new ArrayList<Integer>();
        var samples = new ArrayList<Sample>();
        var problems = new ArrayList<Issue>();
        var seen = new HashMap<String,Integer>();
        MessageDigest hash;
        try {
            hash = MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
        var user = write ? UserUtil.getUser() : null;
        var now = new Date();
        class Scan {
            int total, errors;
            void flush() {
                if (!batch.isEmpty()) {
                    controller.saveImportBatch(new ArrayList<>(batch), List.copyOf(numbers));
                    numbers.clear();
                    batch.clear();
                }
            }
            void accept(ImportSheet.Line line) {
                E model;
                try {
                    model = type.getDeclaredConstructor().newInstance();
                } catch (ReflectiveOperationException ex) {
                    throw invalid("无法初始化导入模型");
                }
                total++;
                var values = new ArrayList<String>();
                int before = problems.size();
                for (int i = 0; i < mapping.size(); i++) {
                    var binding = bindings.get(mapping.get(i));
                    if (binding == null) continue;
                    String text = Objects.toString(line.values().get(i), "").strip();
                    try {
                        if (line.formulas().contains(i)) throw invalid("请将公式转换为值");
                        Object value = convert(binding, text);
                        binding.field.set(model, value);
                        ValidatorUtil.verifyField(model, binding.column.key);
                        values.add(display(value, binding.column));
                    } catch (IllegalAccessException ex) {
                        throw invalid("无法设置导入字段");
                    } catch (ServiceException ex) {
                        problems.add(new Issue(line.number(), i+1, binding.column.label, ex.getErrorMessage()));
                    }
                }
                if (before == problems.size()) {
                    if (values.stream().allMatch(String::isEmpty)) {
                        problems.add(new Issue(line.number(), 0, "", "已匹配的列均为空"));
                    } else {
                        var digest = HexFormat.of().formatHex(hash.digest(JSON.writeValueAsBytes(values)));
                        Integer first = seen.putIfAbsent(digest, line.number());
                        if (first != null) problems.add(new Issue(line.number(), 0, "", "与第 " + first + " 行重复"));
                    }
                }
                if (before != problems.size()) {
                    errors++;
                    if (write) throw invalid("预检结果已变化，请重新预检");
                    if (problems.size() > 100000) throw invalid("错误超过 10 万项，请先修正映射或拆分文件");
                    return;
                }
                if (!write && samples.size() < 20) samples.add(new Sample(line.number(), values));
                if (!write) return;
                model.setIzManual(true);
                model.setCreateBy(user.getId());
                model.setUpdateBy(user.getId());
                model.setCreateTime(now);
                model.setUpdateTime(now);
                batch.add(model);
                numbers.add(line.number());
                if (batch.size() == 1000) flush();
            }
        }
        var scan = new Scan();
        var numeric = new HashSet<Integer>();
        for (int i = 0; i < mapping.size(); i++) {
            var binding = bindings.get(mapping.get(i));
            if (binding != null && Number.class.isAssignableFrom(binding.field.getType())) numeric.add(i);
        }
        ImportSheet.read(file, headers, numeric, scan::accept);
        if (scan.total == 0) throw invalid("工作表没有数据行");
        if (write) scan.flush();
        return new Preview(scan.total, scan.errors, samples, problems);
    }
}
