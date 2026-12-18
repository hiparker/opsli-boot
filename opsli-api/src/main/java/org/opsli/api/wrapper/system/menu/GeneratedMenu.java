package org.opsli.api.wrapper.system.menu;

import java.util.List;

/** 生成菜单的预览和实际写入共用同一份路径和按钮定义。 */
public record GeneratedMenu(String component, String url, List<Button> buttons) {
    public record Button(String title, String permission) {}

    public static GeneratedMenu from(MenuFullModel model) {
        String module = model.getModuleName();
        String sub = model.getSubModuleName();
        String prefix = part(module) + part(sub);
        return new GeneratedMenu("views/modules/" + module + "/" + sub + "/index", sub, List.of(
                new Button("查看", prefix + "select"), new Button("新增", prefix + "insert"),
                new Button("修改", prefix + "update"), new Button("删除", prefix + "delete"),
                new Button("导入", prefix + "import"), new Button("导出", prefix + "export")));
    }

    private static String part(String name) {
        return name == null || name.isEmpty() ? "" : name + "_";
    }
}
