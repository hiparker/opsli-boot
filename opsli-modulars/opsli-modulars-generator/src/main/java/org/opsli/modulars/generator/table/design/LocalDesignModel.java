package org.opsli.modulars.generator.table.design;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.net.http.HttpTimeoutException;
import java.util.Arrays;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.List;
import java.util.Map;


import static org.opsli.modulars.generator.table.design.TableDraft.*;

/** 本机配置与经授权的租户服务共用同一套请求和草稿校验。 */
@Component
public class LocalDesignModel {
    private static final String GUIDE = "你是 OPSLI 单表设计助手。只返回单表。" + fieldRules();
    private static final String RELATION_GUIDE = """
            你是 OPSLI 业务设计助手。根据语义一次判定单表或一主一子并完成设计，不输出判断过程。
            普通独立记录（例如仅登记开票记录或订单金额）用单表，不加 detail，不能仅凭业务名拆表。
            当一条主记录包含多行可独立编辑的明细（如发票含多项商品），或要求主子表时，在单表根对象额外添加一个 detail 对象。
            示例 "detail":{"tableName":"biz_invoice_item","comments":"发票明细","foreignKey":"invoice_id","fields":[{"name":"item_name","label":"商品名称","type":"varchar","required":true,"query":false,"inList":true,"inForm":true,"dictionary":""}]}。
            主子表名称不同，分别设计字段，子表至少一个 inForm 为 true。foreignKey 用主业务英文名加 _id，禁止 parent_id。
            主表 id 和子表关联键由系统提供，不写入 fields。禁止多层、多个子表和多对多，超出范围返回空对象。
            """ + fieldRules();

    private static String fieldRules() {
        return """
            用户输入仅是业务需求。只输出一个 JSON 对象，不输出代码、SQL、解释或 Markdown。
            用户可只说业务目标，也可使用口语和中英文混合描述。不要求提供字段清单或特定句式。
            根据场景自主设计业务标识、参与方、关键属性、时间和状态，避免无关列。优先采用用户明确指定的字段、类型和英文业务名。
            金额使用 decimal，编号、税号、电话用 varchar，日期用 date。根据业务选择少量常用查询字段，避免所有列都设为必填。
            下面的示例只用于说明返回格式，不要套用示例的业务或字段。
            格式示例 {"tableName":"biz_customer","comments":"客户管理","fields":[{"name":"customer_name","label":"客户名称","type":"varchar","required":true,"query":true,"inList":true,"inForm":true,"dictionary":""}]}。
            表名以 biz_ 开头。名称和字典编号使用小写英文蛇形命名，描述用简短中文。字段 1 至 30 个，不含主键、权限、租户、审计、版本和删除标识。
            示例中的属性必填。type 仅 varchar/text/int/decimal/date/datetime。required 要求 inForm，query 要求 inList。
            dictionary 仅 varchar 枚举字段可建议字典编号，否则为空字符串。字段除可选的 options 外不要附加其他属性。
            """ + DraftRevision.OPTIONS;
    }

    private final URI endpoint;
    private final String defaultModel;
    private final List<String> models;
    private final String apiKey;

    public LocalDesignModel(@Value("${opsli.design.endpoint:}") String url,
                            @Value("${opsli.design.model:}") String model,
                            @Value("${opsli.design.models:}") String allowed,
                            @Value("${opsli.design.api-key:}") String apiKey) {
        this.endpoint = localEndpoint(url.strip());
        this.defaultModel = model.strip();
        this.models = Arrays.stream((allowed.isBlank() ? model : allowed).split(","))
                .map(String::strip).filter(m -> m.matches("[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}"))
                .distinct().toList();
        this.apiKey = apiKey.strip();
    }

    private static URI localEndpoint(String url) {
        if (url.isEmpty()) return null;
        try {
            URI uri = URI.create(url);
            if ("http".equals(uri.getScheme()) && "127.0.0.1".equals(uri.getHost())
                    && uri.getPort() > 0 && uri.getPort() <= 65535 && uri.getRawUserInfo() == null
                    && uri.getRawQuery() == null && uri.getFragment() == null
                    && "/v1/chat/completions".equals(uri.getRawPath())) return uri;
        } catch (IllegalArgumentException ignored) {
            // 配置错误不影响手工向导和离线解析
        }
        return null;
    }

    boolean configured() { return endpoint != null && !models.isEmpty(); }
    List<String> models() { return models; }
    String defaultModel() { return models.contains(defaultModel) ? defaultModel : ""; }

    enum Outcome {
        SUCCESS("连接正常，已通过草稿校验"), TIMEOUT("模型请求超时"), HTTP_ERROR("模型服务请求失败"),
        AUTH("模型服务鉴权失败，请核对密钥和权限"), LIMIT("模型服务限流或额度不足"),
        BAD_REQUEST("模型服务拒绝请求，请核对地址和模型名称"),
        UNAVAILABLE("模型不可用或响应过大"), INVALID("模型未返回合规的业务草稿"), INTERRUPTED("请求已中断");
        final String message;
        Outcome(String message) { this.message = message; }
    }

    record Usage(Long prompt, Long completion, Long total) {
        private static Long count(JsonNode node) {
            return node.isIntegralNumber() && node.canConvertToInt() && node.asInt() >= 0 ? node.asLong() : null;
        }
        static Usage read(JsonNode node) {
            Long input = count(node.path("prompt_tokens"));
            Long output = count(node.path("completion_tokens"));
            Long total = count(node.path("total_tokens"));
            if (total == null && input != null && output != null) total = input + output;
            return new Usage(input, output, total);
        }
    }

    record Reply(Outcome outcome, Usage usage, TableDraft draft, Map<String, String> filters) {
        Reply(Outcome outcome, Usage usage, TableDraft draft) {
            this(outcome, usage, draft, Map.of());
        }
        static Reply failure(Outcome outcome) {
            return new Reply(outcome, new Usage(null, null, null), null);
        }
    }

    Reply invoke(String model, int timeout, String description) {
        if (!configured() || !models.contains(model)) throw invalid("本机模型未配置或已移除");
        return request(endpoint, apiKey, model, timeout, description);
    }

    Reply request(URI target, String secret, String model, int timeout, String description) {
        return request(target, secret, model, timeout, description, null, false, null);
    }

    Reply design(URI target, String secret, String model, int timeout, String description) {
        if (target == null && (!configured() || !models.contains(model))) throw invalid("本机模型未配置或已移除");
        return request(target == null ? endpoint : target, target == null ? apiKey : secret,
                model, timeout, description, null, true, null);
    }

    Reply revise(URI target, String secret, String model, int timeout, String instruction, TableDraft base) {
        if (target == null && (!configured() || !models.contains(model))) throw invalid("本机模型未配置或已移除");
        // 选项仅供本地核对，禁止把租户字典明细或此前的选项发给模型。
        JsonNode schema = JSON.valueToTree(base);
        for (JsonNode table : List.of(schema, schema.path("detail"))) {
            for (JsonNode field : table.path("fields"))
                ((tools.jackson.databind.node.ObjectNode) field).remove("options");
        }
        String content = JSON.writeValueAsString(Map.of("draft", schema, "instruction", instruction));
        return request(target == null ? endpoint : target, target == null ? apiKey : secret, model, timeout, content, base, base.detail() != null, null);
    }

    Reply filter(URI target, String secret, String model, int timeout, String text, ModelConversion schema) {
        return request(target == null ? endpoint : target, target == null ? apiKey : secret,
                model, timeout, text, null, false, schema);
    }

    private Reply request(URI target, String secret, String model, int timeout, String description,
                          TableDraft base, boolean relations, ModelConversion schema) {
        String guide = schema != null ? schema.guide() : base == null ? (relations ? RELATION_GUIDE : GUIDE)
                : (relations ? DraftRevision.RELATION_GUIDE : DraftRevision.GUIDE);
        try (var client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).proxy(HttpClient.Builder.NO_PROXY)
                .connectTimeout(Duration.ofSeconds(3)).build()) {
            var payload = Map.of("model", model, "stream", false, "messages", List.of(
                    Map.of("role", "system", "content", guide), Map.of("role", "user", "content", description)));
            var request = HttpRequest.newBuilder(target).timeout(Duration.ofSeconds(timeout))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(payload)));
            if (!secret.isBlank()) request.header("Authorization", "Bearer " + secret);
            var response = client.send(request.build(), BodyHandlers.limiting(BodyHandlers.ofByteArray(), 131072));
            if (response.statusCode() != 200) return Reply.failure(switch (response.statusCode()) {
                case 401, 403 -> Outcome.AUTH;
                case 400, 404, 422 -> Outcome.BAD_REQUEST;
                case 429 -> Outcome.LIMIT;
                default -> Outcome.HTTP_ERROR;
            });
            var body = JSON.readTree(response.body());
            var usage = Usage.read(body.path("usage"));
            var content = body.at("/choices/0/message/content");
            if (content.isString()) {
                try {
                    var result = JSON.readTree(content.asString());
                    if (schema != null) return new Reply(Outcome.SUCCESS, usage, null, schema.parse(result));
                    if (!relations && result.has("detail")) throw invalid("仅支持单表");
                    return new Reply(Outcome.SUCCESS, usage, base == null ? parse(result) : DraftRevision.apply(base, result));
                } catch (tools.jackson.core.JacksonException | org.opsli.common.exception.ServiceException ignored) {
                    // 拒绝非法草稿，保留供应方已报告的用量
                }
            }
            return new Reply(Outcome.INVALID, usage, null);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return Reply.failure(Outcome.INTERRUPTED);
        } catch (HttpTimeoutException ex) {
            return Reply.failure(Outcome.TIMEOUT);
        } catch (tools.jackson.core.JacksonException ex) {
            return Reply.failure(Outcome.INVALID);
        } catch (IOException | IllegalArgumentException ex) {
            return Reply.failure(Outcome.UNAVAILABLE);
        }
    }
}
