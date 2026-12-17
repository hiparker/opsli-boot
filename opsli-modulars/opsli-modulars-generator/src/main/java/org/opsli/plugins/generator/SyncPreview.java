package org.opsli.plugins.generator;

import java.util.List;

/** 仅返回待执行的字段定义和校验值，执行时由服务器重新计算 SQL。 */
public record SyncPreview(String tableName, String operation, List<String> columns, String fingerprint) {}
