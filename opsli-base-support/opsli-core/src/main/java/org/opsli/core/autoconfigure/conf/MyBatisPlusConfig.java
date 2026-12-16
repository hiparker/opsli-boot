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
package org.opsli.core.autoconfigure.conf;

import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.BlockAttackInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.github.pagehelper.PageInterceptor;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import java.util.Properties;


/**
 * MyBatis - Plus 配置
 *
 * @author Pace
 * @date 2020-09-15
 */
@EnableTransactionManagement
@Configuration
public class MyBatisPlusConfig {

	/**
	 * 相关拦截器
	 */
	@Bean
	public MybatisPlusInterceptor mybatisPlusInterceptor() {
		MybatisPlusInterceptor mybatisPlusInterceptor = new MybatisPlusInterceptor();

		// 乐观锁
		mybatisPlusInterceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());

		// 防止全表更新与删除插件 - 安全加固
		// 拦截无 WHERE 条件的 UPDATE/DELETE，避免因业务 bug 或 SQL 注入导致整表数据被清空
		mybatisPlusInterceptor.addInnerInterceptor(new BlockAttackInnerInterceptor());

		return mybatisPlusInterceptor;
	}

	// 由 MyBatis-Plus 统一注册插件，避免引入第二套 SqlSessionFactory 自动配置
	@Bean
	public PageInterceptor pageInterceptor(Environment environment) {
		System.setProperty("pagehelper.banner", "false");
		PageInterceptor interceptor = new PageInterceptor();
		interceptor.setProperties(Binder.get(environment).bind("pagehelper", Properties.class)
				.orElseGet(Properties::new));
		return interceptor;
	}
}
