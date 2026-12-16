/**
 * Copyright 2020 OPSLI 快速开发平台 https://www.opsli.com
 * <p>
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 * <p>
 * http://www.apache.org/licenses/LICENSE-2.0
 * <p>
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the
 * License for the specific language governing permissions and limitations under
 * the License.
 */
package org.opsli.modulars.system.role.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.google.common.collect.Lists;
import org.apache.commons.lang3.StringUtils;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.utils.UserUtil;
import org.opsli.modulars.system.SystemMsg;
import org.opsli.modulars.system.menu.entity.SysMenu;
import org.opsli.modulars.system.role.entity.SysRoleMenuRef;
import org.opsli.modulars.system.role.mapper.RoleMenuRefMapper;
import org.opsli.modulars.system.role.service.IRoleMenuRefService;
import org.opsli.modulars.system.user.service.IUserRoleRefService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;


/**
 * 角色 - 菜单 Service Impl
 *
 * @author Pace
 * @date 2020-09-17 13:07
 */
@Service
public class RoleMenuRefServiceImpl extends ServiceImpl<RoleMenuRefMapper,SysRoleMenuRef> implements IRoleMenuRefService {

    @Autowired(required = false)
    private RoleMenuRefMapper mapper;

    @Lazy
    @Autowired
    private IUserRoleRefService iUserRoleRefService;

    @Override
    public List<SysMenu> getPerms(String roleId) {
        return mapper.queryAllPerms(roleId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean setPerms(String roleId, String[] permsIds) {
        if (StringUtils.isBlank(roleId)) {
            throw new ServiceException(SystemMsg.EXCEPTION_ROLE_ID_NOT_NULL);
        }
        // 缺失参数与显式清空必须区分，校验通过后才替换原有配置
        if (permsIds == null || Arrays.stream(permsIds).anyMatch(StringUtils::isBlank)) {
            throw new ServiceException(SystemMsg.EXCEPTION_ROLE_PERMS_ERROR);
        }
        this.delPermsByRoleIds(List.of(roleId));
        if (permsIds.length != 0) {
            List<SysRoleMenuRef> list = Lists.newArrayListWithCapacity(permsIds.length);
            for (String id : new LinkedHashSet<>(Arrays.asList(permsIds))) {
                var entity = new SysRoleMenuRef();
                entity.setRoleId(roleId);
                entity.setMenuId(id);
                list.add(entity);
            }
            if (!super.saveBatch(list)) {
                throw new ServiceException(SystemMsg.EXCEPTION_ROLE_PERMS_ERROR);
            }
        }
        clearCache(roleId);
        return true;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean setPermsV2(String roleId, String[] permsIds) {
        return setPerms(roleId, permsIds);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean delPermsByMenuIds(List<String> menuIds){
        QueryWrapper<SysRoleMenuRef> queryWrapper = new QueryWrapper<>();
        queryWrapper.in("menu_id", menuIds);
        return this.remove(queryWrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean delPermsByRoleIds(List<String> menuIds){
        QueryWrapper<SysRoleMenuRef> queryWrapper = new QueryWrapper<>();
        queryWrapper.in("role_id", menuIds);
        return this.remove(queryWrapper);
    }

    // =========================

    /**
     * 清除缓存
     * @param roleId 角色ID
     */
    protected void clearCache(String roleId) {
        UserUtil.refreshRoleAssignments(iUserRoleRefService.getUserIdListByRoleId(roleId));
    }
}
