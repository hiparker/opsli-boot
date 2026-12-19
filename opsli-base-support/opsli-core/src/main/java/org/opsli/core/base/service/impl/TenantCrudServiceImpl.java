package org.opsli.core.base.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.opsli.api.base.warpper.ApiWrapper;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.base.entity.BaseEntity;
import org.opsli.core.utils.UserUtil;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;

/** 仅供显式启用租户字段的生成模块使用。写入前锁定可访问的行，沿用基类版本检查和逻辑删除。 */
public abstract class TenantCrudServiceImpl<M extends BaseMapper<T>, T extends BaseEntity & TenantCrudServiceImpl.Owned,
        E extends ApiWrapper> extends CrudServiceImpl<M, T, E> {
    public interface Owned {
        void setTenantId(String tenantId);
    }

    private static ServiceException denied() {
        return new ServiceException(50150, "记录不存在或不可访问");
    }

    private static String tenant() {
        var user = UserUtil.getUser();
        if (user == null || user.getTenantId() == null || user.getTenantId().isBlank()) throw denied();
        return user.getTenantId();
    }

    @Override
    protected T transformM2T(E model) {
        T entity = super.transformM2T(model);
        entity.setTenantId(tenant());
        return entity;
    }

    @Override
    protected List<T> transformMs2Ts(List<E> models) {
        var rows = super.transformMs2Ts(models);
        var owner = tenant();
        rows.forEach(row -> row.setTenantId(owner));
        return rows;
    }

    @Override
    public E get(String id) {
        if (id == null || id.isBlank()) throw denied();
        var rows = findList(new QueryWrapper<T>().eq("id", id));
        if (rows.isEmpty() || !id.equals(rows.getFirst().getId())) throw denied();
        return transformT2M(rows.getFirst());
    }

    @Override
    public E get(E model) {
        return get(model.getId());
    }

    // CrudServiceImpl 的 findList、分页和导出统一通过 QueryTenantHandler 添加当前租户。
    @Override
    protected <Q extends BaseEntity> QueryWrapper<Q> addHandler(Class<Q> type, QueryWrapper<Q> query) {
        tenant();
        return super.addHandler(type, query);
    }

    private void lockOwned(String[] ids) {
        var requested = new HashSet<>(Arrays.asList(ids));
        if (requested.stream().anyMatch(id -> id == null || id.isBlank())) throw denied();
        var rows = findList(new QueryWrapper<T>().select("id").in("id", requested)
                .orderByAsc("id").last("FOR UPDATE"));
        if (!requested.equals(rows.stream().map(BaseEntity::getId).collect(Collectors.toSet()))) throw denied();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public E update(E model) {
        lockOwned(new String[]{model.getId()});
        return super.update(model);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean delete(String id) {
        return deleteAll(new String[]{id});
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean delete(E model) {
        return model != null && delete(model.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteAll(Collection<E> models) {
        return models != null && deleteAll(models.stream().map(ApiWrapper::getId).toArray(String[]::new));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteAll(String[] ids) {
        if (ids == null || ids.length == 0) return false;
        lockOwned(ids);
        return super.deleteAll(ids);
    }
}
