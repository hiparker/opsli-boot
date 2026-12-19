package org.opsli;

import com.alibaba.excel.annotation.ExcelProperty;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackagingURIHelper;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.opsli.api.base.warpper.ApiWrapper;
import org.opsli.api.wrapper.system.dict.DictWrapper;
import org.opsli.api.wrapper.system.user.UserModel;
import org.opsli.common.annotation.validator.Validator;
import org.opsli.common.enums.ValidatorType;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.base.controller.BaseRestController;
import org.opsli.core.base.controller.ImportSheet;
import org.opsli.core.base.controller.SmartExcel;
import org.opsli.core.base.service.interfaces.CrudServiceInterface;
import org.opsli.core.utils.DictUtil;
import org.opsli.core.utils.UserUtil;
import org.opsli.modulars.system.dict.entity.SysDict;
import org.opsli.plugins.excel.annotation.ExcelInfo;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SmartExcelTest {
    public static class Record extends ApiWrapper {
        @ExcelProperty("编号") @Validator(ValidatorType.IS_NOT_NULL) private String reference;
        @ExcelProperty("日期") @JsonFormat(pattern="yyyy-MM-dd") private Date day;
        @ExcelProperty("时间") private Date timestamp;
        @ExcelProperty("数量") private Integer amount;
        @ExcelProperty("状态") @ExcelInfo(dictType="tdict_test") private String state;
        @ExcelProperty("租户") private String tenantId;
    }
    static class Controller extends BaseRestController<SysDict, Record, CrudServiceInterface<SysDict, Record>> {
        @Override protected Class<Record> importType() { return Record.class; }
    }
    private final Controller controller = new Controller();
    private final List<String> keys = List.of("reference","day","amount");

    private MockMultipartFile sheet(boolean xls, boolean formula) throws Exception {
        try (Workbook book = xls ? new HSSFWorkbook() : new XSSFWorkbook(); var bytes = new ByteArrayOutputStream()) {
            var data = book.createSheet();
            var header = data.createRow(0);
            for(int i=0;i<3;i++) header.createCell(i).setCellValue("标题" + i);
            var style=book.createCellStyle();
            style.setDataFormat((short)14);
            var row=data.createRow(1);
            row.createCell(0).setCellValue("00012");
            var date=row.createCell(1);
            date.setCellValue(LocalDate.of(2026,2,5));
            date.setCellStyle(style);
            row.createCell(2).setCellValue(7);
            var duplicate=data.createRow(3);
            duplicate.createCell(0).setCellValue("00012");
            duplicate.createCell(1).setCellValue("2026-02-05");
            duplicate.createCell(2).setCellValue("7");
            var bad=data.createRow(4);
            bad.createCell(1).setCellValue("2026-02-29");
            bad.createCell(2).setCellValue("1.2");
            if (formula) data.createRow(5).createCell(0).setCellFormula("1+1");
            book.write(bytes);
            return new MockMultipartFile("file", xls?"input.xls":"input.xlsx",null,bytes.toByteArray());
        }
    }

    // POI 默认将日期写成数值。这里直接构造 OOXML 日期类型，覆盖其他导出工具产生的文件。
    private MockMultipartFile isoSheet(String rows) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var book = new XSSFWorkbook()) {
            book.createSheet();
            book.write(bytes);
        }
        try (var pkg = OPCPackage.open(new ByteArrayInputStream(bytes.toByteArray()))) {
            var sheet = pkg.getPart(PackagingURIHelper.createPartName("/xl/worksheets/sheet1.xml"));
            String xml = """
                    <x:worksheet xmlns:x="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <x:sheetData>
                        <x:row r="1"><x:c r="A1" t="str"><x:v>编号</x:v></x:c>
                          <x:c r="B1" t="str"><x:v>日期</x:v></x:c></x:row>
                        %s
                      </x:sheetData>
                    </x:worksheet>
                    """.formatted(rows);
            sheet.clear();
            try (var out = sheet.getOutputStream()) {
                out.write(xml.getBytes(StandardCharsets.UTF_8));
            }
            bytes.reset();
            pkg.save(bytes);
        }
        return new MockMultipartFile("file", "iso.xlsx", null, bytes.toByteArray());
    }

    @Test void isoCellsPreserveCalendarDayAndReportInvalidValuesAtTheirOriginalRows() throws Exception {
        var file = isoSheet("""
                <x:row r="2"><x:c r="A2" t="str"><x:v>001</x:v></x:c>
                  <x:c r="B2" t="d"><x:v>2026-12-06T00:00:00.000Z</x:v></x:c></x:row>
                <x:row r="3"><x:c r="A3" t="str"><x:v>001</x:v></x:c>
                  <x:c r="B3" t="str"><x:v>2026-12-06</x:v></x:c></x:row>
                <x:row r="5"><x:c r="A5" t="str"><x:v>002</x:v></x:c>
                  <x:c r="B5" t="d"><x:v>2026-02-29T00:00:00Z</x:v></x:c></x:row>
                <x:row r="6"><x:c r="A6" t="str"><x:v>003</x:v></x:c>
                  <x:c r="B6" t="d"><x:f>TODAY()</x:f><x:v>2026-12-08</x:v></x:c></x:row>
                <x:row r="7"><x:c r="A7" t="str"><x:v>004</x:v></x:c>
                  <x:c r="B7" t="d"><x:v>2024-02-29</x:v></x:c></x:row>
                """);
        var excel = controller.smartExcel(new String[]{"reference", "day"});
        var result = excel.scan(file, ImportSheet.headers(file), List.of("reference", "day"), false);
        assertThat(result.total()).isEqualTo(5);
        assertThat(result.samples()).containsExactly(
                new SmartExcel.Sample(2, List.of("001", "2026-12-06")),
                new SmartExcel.Sample(7, List.of("004", "2024-02-29")));
        assertThat(result.issues()).extracting(SmartExcel.Issue::row).containsExactly(3, 5, 6);
        assertThat(result.issues().getFirst().message()).contains("第 2 行重复");
        assertThat(result.issues().get(1).column()).isEqualTo(2);
        assertThat(result.issues().get(1).message()).contains("日期");
        assertThat(result.issues().getLast().message()).contains("公式");
    }

    @Test void isoTimestampsUseBusinessZoneOnlyWhenAnOffsetIsGiven() throws Exception {
        var file = isoSheet("""
                <x:row r="2"><x:c r="B2" t="d"><x:v>2026-12-06T16:30:05Z</x:v></x:c></x:row>
                <x:row r="3"><x:c r="B3" t="d"><x:v>2026-12-06T09:20:15</x:v></x:c></x:row>
                <x:row r="4"><x:c r="B4" t="d"><x:v>2026-12-06T10:00:00+09:00</x:v></x:c></x:row>
                """);
        var excel = controller.smartExcel(new String[]{"timestamp"});
        var result = excel.scan(file, ImportSheet.headers(file), List.of("", "timestamp"), false);
        assertThat(result.samples()).containsExactly(
                new SmartExcel.Sample(2, List.of("2026-12-07 00:30:05")),
                new SmartExcel.Sample(3, List.of("2026-12-06 09:20:15")),
                new SmartExcel.Sample(4, List.of("2026-12-06 09:00:00")));
    }

    @Test void previewAndBatchReceiveTheSameDayAndInstant() throws Exception {
        var file = isoSheet("""
                <x:row r="2"><x:c r="A2" t="d"><x:v>2026-12-06T00:00:00+10:00</x:v></x:c>
                  <x:c r="B2" t="d"><x:v>2026-12-06T16:30:05.000Z</x:v></x:c></x:row>
                """);
        var sink = new Controller() {
            int batches;
            @Override protected void saveImportBatch(List<Record> batch, List<Integer> rows) {
                batches++;
                assertThat(rows).containsExactly(2);
                assertThat(batch).hasSize(1);
                assertThat(batch.getFirst().day.toInstant()).isEqualTo(Instant.parse("2026-12-05T16:00:00Z"));
                assertThat(batch.getFirst().timestamp.toInstant()).isEqualTo(Instant.parse("2026-12-06T16:30:05Z"));
            }
        };
        var mapping = List.of("day", "timestamp");
        var excel = sink.smartExcel(mapping.toArray(String[]::new));
        var headers = ImportSheet.headers(file);
        assertThat(excel.scan(file, headers, mapping, false).samples()).containsExactly(
                new SmartExcel.Sample(2, List.of("2026-12-06", "2026-12-07 00:30:05")));
        assertThat(sink.batches).isZero();
        try (var users = mockStatic(UserUtil.class)) {
            users.when(UserUtil::getUser).thenReturn(new UserModel());
            excel.scan(file, headers, mapping, true);
        }
        assertThat(sink.batches).isOne();
    }

    @Test void timeAndSubsecondsAreNotSilentlyDropped() throws Exception {
        var file = isoSheet("""
                <x:row r="2"><x:c r="A2" t="d"><x:v>2026-12-06T04:00:00Z</x:v></x:c>
                  <x:c r="B2" t="d"><x:v>2026-12-06T00:00:00.789Z</x:v></x:c></x:row>
                """);
        var mapping = List.of("day", "timestamp");
        var excel = controller.smartExcel(mapping.toArray(String[]::new));
        var result = excel.scan(file, ImportSheet.headers(file), mapping, false);
        assertThat(result.invalidRows()).isOne();
        assertThat(result.issues()).extracting(SmartExcel.Issue::column).containsExactly(1, 2);
        assertThat(result.issues().get(0).message()).contains("非零时间");
        assertThat(result.issues().get(1).message()).contains("小数秒");
    }

    @Test void realDatesDuplicateAndCellCoordinatesInBothFormats() throws Exception {
        var excel = controller.smartExcel(keys.toArray(String[]::new));
        for (boolean xls : List.of(false,true)) {
            var file = sheet(xls,true);
            var headers = ImportSheet.headers(file);
            assertThat(headers).containsExactly("标题0","标题1","标题2");
            var result = excel.scan(file,headers,keys,false);
            assertThat(result.samples()).as(result.issues().toString()).containsExactly(
                    new SmartExcel.Sample(2,List.of("00012","2026-02-05","7")));
            assertThat(result.invalidRows()).as("xls=" + xls + result.issues()).isEqualTo(3);
            assertThat(result.issues()).extracting(SmartExcel.Issue::row).containsExactly(4,5,5,5,6);
            assertThat(result.issues().getFirst().message()).contains("第 2 行重复");
            assertThat(result.issues().getLast().message()).contains("公式");
        }
    }

    @Test void numberDisplayMustNotRoundFractionalQuantitiesIntoIntegers() throws Exception {
        try (var book = new XSSFWorkbook(); var bytes = new ByteArrayOutputStream()) {
            var data = book.createSheet();
            data.createRow(0).createCell(0).setCellValue("数量");
            var amount = data.createRow(1).createCell(0);
            var style = book.createCellStyle();
            style.setDataFormat((short) 1);
            amount.setCellStyle(style);
            amount.setCellValue(1.2);
            book.write(bytes);
            var file = new MockMultipartFile("file", "numbers.xlsx", null, bytes.toByteArray());
            var excel = controller.smartExcel(new String[]{"amount"});
            var preview = excel.scan(file, ImportSheet.headers(file), List.of("amount"), false);
            assertThat(preview.issues()).extracting(SmartExcel.Issue::row).containsExactly(2);
        }
    }

    @Test void rejectMissingDuplicateSystemOrUnknownTargets() throws Exception {
        var excel = controller.smartExcel(keys.toArray(String[]::new));
        var file=sheet(false,false);
        var headers=ImportSheet.headers(file);
        for (var mapping : List.of(List.of("","day",""), List.of("reference","reference",""),
                List.of("reference","tenantId",""), List.of("reference","other",""),List.of("reference")))
            assertThatThrownBy(() -> excel.check(headers,mapping,true)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> controller.smartExcel(new String[]{"tenantId"})).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> excel.scan(file,List.of("A","B","C"),keys,false)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> ImportSheet.headers(new MockMultipartFile("file","bad.xlsx",null,new byte[]{2})))
                .isInstanceOf(ServiceException.class);
    }

    @Test void dictionaryLabelsBecomeValuesAndUnknownOptionsAreRejected() throws Exception {
        try (var dict=mockStatic(DictUtil.class)) {
            var option=new DictWrapper();
            option.setDictName("00012");
            option.setDictValue("ACTIVE");
            dict.when(()->DictUtil.getDictList("tdict_test")).thenReturn(List.of(option));
            var file=sheet(false,false);
            var excel=controller.smartExcel(new String[]{"state","amount"});
            var good=excel.scan(file,ImportSheet.headers(file),List.of("state","","amount"),false);
            assertThat(good.samples().getFirst().values()).containsExactly("ACTIVE","7");
            var bad=excel.scan(file,ImportSheet.headers(file),List.of("","state",""),false);
            assertThat(bad.issues().getFirst().message()).contains("字典");
        }
    }
}
