import org.junit.jupiter.api.Test;
import org.opsli.api.wrapper.system.dict.DictModel;
import org.opsli.common.exception.ServiceException;
import org.opsli.common.msg.ValidatorMsg;
import org.opsli.core.utils.ValidatorUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

class TestValidatorUtil {

    private static DictModel dict(String code) {
        var model = new DictModel();
        model.setTypeCode(code);
        model.setTypeName("测试名称");
        model.setIzLock("1");
        return model;
    }

    @Test
    void acceptsValidDictionaryAndOptionalRemark() {
        var model = dict("type_001");
        assertDoesNotThrow(() -> ValidatorUtil.verify(model));
        model.setRemark("备注123");
        assertDoesNotThrow(() -> ValidatorUtil.verify(model));
    }

    @Test
    void reportsTheRequiredFieldAndAllowsCorrection() {
        var model = dict(null);
        var error = assertThrows(ServiceException.class, () -> ValidatorUtil.verify(model));
        assertThat(error.getCode()).isEqualTo(ValidatorMsg.EXCEPTION_IS_NOT_NULL.getCode());
        assertThat(error.getMessage()).contains("字典类型编号");
        model.setTypeCode("fixed");
        assertDoesNotThrow(() -> ValidatorUtil.verify(model));
    }

    @Test
    void rejectsPunctuationInDictionaryCode() {
        var error = assertThrows(ServiceException.class, () -> ValidatorUtil.verify(dict("a.b")));
        assertThat(error.getCode()).isEqualTo(ValidatorMsg.EXCEPTION_IS_GENERAL.getCode());
    }

    @Test
    void countsUtf8BytesAtTheRemarkLimit() {
        var model = dict("type");
        model.setRemark("字".repeat(85));
        assertDoesNotThrow(() -> ValidatorUtil.verify(model));
        model.setRemark(model.getRemark() + "a");
        var error = assertThrows(ServiceException.class, () -> ValidatorUtil.verify(model));
        assertThat(error.getCode()).isEqualTo(ValidatorMsg.EXCEPTION_IS_MAX.getCode());
        assertThat(error.getMessage()).contains("备注");
    }

    @Test
    void rejectsOversizedInput() {
        var model = dict("type");
        model.setRemark("a".repeat(15000));
        var error = assertThrows(ServiceException.class, () -> ValidatorUtil.verify(model));
        assertThat(error.getCode()).isEqualTo(ValidatorMsg.EXCEPTION_IS_MAX.getCode());
    }

    @Test
    void ignoresEmptyInputAndNullElements() {
        ValidatorUtil.verify(null);
        ValidatorUtil.verifyBatch(null);
        ValidatorUtil.verifyBatch(List.of());
        ValidatorUtil.verifyBatch(Arrays.asList(dict("first"), null, dict("last")));
    }

    @Test
    void validatesEveryRowBeyondTenAndCanRetryAfterCorrection() {
        var batch = new ArrayList<DictModel>();
        for (int i = 0; i < 25; i++) {
            batch.add(dict("code" + i));
        }
        batch.getLast().setIzLock("");
        var error = assertThrows(ServiceException.class, () -> ValidatorUtil.verifyBatch(batch));
        assertThat(error.getCode()).isEqualTo(ValidatorMsg.EXCEPTION_IS_NOT_NULL.getCode());
        assertThat(error.getMessage()).contains("是否内置数据");
        batch.getLast().setIzLock("0");
        assertDoesNotThrow(() -> ValidatorUtil.verifyBatch(batch));
    }
}
