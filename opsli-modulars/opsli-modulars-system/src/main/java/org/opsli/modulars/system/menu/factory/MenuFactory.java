package org.opsli.modulars.system.menu.factory;

import org.opsli.api.wrapper.system.menu.GeneratedMenu;
import java.util.ArrayList;
import org.opsli.api.wrapper.system.menu.MenuFullModel;
import org.opsli.api.wrapper.system.menu.MenuModel;
import org.opsli.common.enums.DictType;

import java.util.List;

/**
 * 菜单生成工厂
 *
 * @author Pace
 * @date 2021-05-04 7:15
 **/
public enum MenuFactory {

    /** 实例 */
    INSTANCE;

    /**
     * 生成菜单模型集合
     * @param model 生成模型
     * @return MenuModel
     */
    public MenuModel createMenu(MenuFullModel model){
        if(model == null){
            return new MenuModel();
        }

        // 标题
        String title = model.getTitle();
        // 子模块名
        var plan = GeneratedMenu.from(model);

        MenuModel menu = new MenuModel();
        menu.setParentId(model.getParentId());
        menu.setMenuName(title);
        menu.setAlwaysShow(DictType.NO_YES_NO.getValue());
        menu.setHidden(DictType.NO_YES_NO.getValue());
        menu.setUrl(plan.url());
        menu.setType(DictType.MENU_MENU.getValue());
        menu.setSortNo(1);
        menu.setLabel(DictType.MENU_LABEL_SYSTEM.getValue());
        menu.setComponent(plan.component());

        return menu;
    }


    /**
     * 生成菜单按钮
     * @param model 生成模型
     * @return MenuModel
     */
    public List<MenuModel> createMenuBtnList(MenuFullModel model){
        if (model == null) return List.of();
        List<MenuModel> buttons = new ArrayList<>();
        for (var button : GeneratedMenu.from(model).buttons()) {
            MenuModel menu = new MenuModel();
            menu.setParentId(model.getParentId());
            menu.setMenuName(button.title());
            menu.setAlwaysShow(DictType.NO_YES_NO.getValue());
            menu.setHidden(DictType.NO_YES_NO.getValue());
            menu.setType(DictType.MENU_BUTTON.getValue());
            menu.setPermissions(button.permission());
            menu.setSortNo(buttons.size() + 1);
            buttons.add(menu);
        }
        return buttons;
    }
}
