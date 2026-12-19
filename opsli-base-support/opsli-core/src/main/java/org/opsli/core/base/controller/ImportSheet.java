package org.opsli.core.base.controller;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.event.AnalysisEventListener;
import com.alibaba.excel.metadata.data.ReadCellData;
import org.apache.poi.ss.usermodel.DateUtil;
import org.opsli.common.exception.ServiceException;
import org.springframework.web.multipart.MultipartFile;

import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Consumer;

/** 第一张工作表的第一行为表头。索引始终使用物理行列，保留中间的空单元格。 */
public final class ImportSheet {
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");
    private ImportSheet() {}

    public record Line(int number, Map<Integer,String> values, Set<Integer> formulas) {}

    static ServiceException invalid(String message) { return new ServiceException(50183, message); }

    public static List<String> headers(MultipartFile file) {
        return read(file, null, Set.of(), null);
    }

    static List<String> read(MultipartFile file, List<String> expected, Set<Integer> numeric, Consumer<Line> consumer) {
        String name = Objects.toString(file.getOriginalFilename(), "").toLowerCase(Locale.ROOT);
        if (file.isEmpty() || file.getSize() > 10 * 1024 * 1024 || !name.matches(".+\\.xlsx?"))
            throw invalid("请选择不超过 10 MB 的 .xls 或 .xlsx 文件");
        var headers = new ArrayList<String>();
        try (var in = file.getInputStream()) {
            EasyExcel.read(in, new AnalysisEventListener<Map<Integer,String>>() {
                private int rows;
                @Override public void invoke(Map<Integer,String> row, AnalysisContext context) {
                    int index = context.readRowHolder().getRowIndex();
                    var formulas = new HashSet<Integer>();
                    context.readRowHolder().getCellMap().forEach((i,cell) -> {
                        if (!(cell instanceof ReadCellData<?> data)) return;
                        if (data.getFormulaData() != null) formulas.add(i);
                        var format = data.getDataFormatData();
                        // Excel 内置短日期受语言环境影响，直接从序列值还原日期和时间
                        if (data.getNumberValue() != null && format != null && format.getIndex() != null
                                && DateUtil.isADateFormat(format.getIndex(), format.getFormat())) {
                            var config = context.readWorkbookHolder().getGlobalConfiguration();
                            var time = DateUtil.getLocalDateTime(data.getNumberValue().doubleValue(),
                                    Boolean.TRUE.equals(config.getUse1904windowing()), true);
                            if (time != null) row.put(i, TIMESTAMP.format(time));
                        } else if (numeric.contains(i) && data.getNumberValue() != null) {
                            // 数字列不能按显示格式取整，文本列则保留格式化后的前导零
                            var number = data.getNumberValue();
                            if (Math.abs((long) number.scale()) > 320) throw invalid("第 " + (index + 1) + " 行数字超出范围");
                            row.put(i, number.toPlainString());
                        }
                    });
                    if (row.isEmpty() && formulas.isEmpty()) return;
                    int last = row.isEmpty() ? -1 : Collections.max(row.keySet());
                    if (headers.isEmpty()) {
                        if (index != 0 || last >= 64 || !formulas.isEmpty()) throw invalid("第一行须为纯文本表头，最多 64 列");
                        for (int i = 0; i <= last; i++) {
                            String title = Objects.toString(row.get(i), "").strip();
                            if (title.isEmpty() || title.length() > 80 || title.chars().anyMatch(Character::isISOControl))
                                throw invalid("第 " + (i+1) + " 列表头为空或格式不正确");
                            headers.add(title);
                        }
                        if (expected != null && !expected.equals(headers)) throw invalid("表头已变更，请重新选择文件");
                        return;
                    }
                    if (consumer == null) return;
                    if (row.values().stream().allMatch(v -> v == null || v.isBlank()) && formulas.isEmpty()) return;
                    if (++rows > 100000) throw invalid("每次最多导入 10 万行，请拆分文件");
                    if (last >= headers.size() && row.entrySet().stream().anyMatch(e ->
                            e.getKey() >= headers.size() && e.getValue() != null && !e.getValue().isBlank()))
                        throw invalid("第 " + (index+1) + " 行存在无表头的数据列");
                    consumer.accept(new Line(index + 1, row, formulas));
                }
                @Override public boolean hasNext(AnalysisContext context) {
                    return consumer != null || headers.isEmpty();
                }
                @Override public void doAfterAllAnalysed(AnalysisContext context) {}
            }).xlsxSAXParserFactoryName(ImportSaxParserFactory.class.getName())
                    .ignoreEmptyRow(false).headRowNumber(0).sheet(0).doRead();
        } catch (ServiceException ex) {
            throw ex;
        } catch (Exception ex) {
            throw invalid("无法处理工作表，请检查文件格式、数据及唯一约束，未写入数据");
        }
        if (headers.isEmpty()) throw invalid("工作表缺少表头");
        return headers;
    }
}
