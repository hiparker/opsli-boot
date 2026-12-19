package org.opsli.modulars.generator.table.design;

import tools.jackson.databind.JsonNode;
import java.util.Map;

/** 业务辅助调用共享平台额度，每种用途独立限定输入和允许返回的键。 */
interface ModelConversion {
    String purpose();
    String failure();
    String guide();
    Map<String,String> parse(JsonNode result);
}
