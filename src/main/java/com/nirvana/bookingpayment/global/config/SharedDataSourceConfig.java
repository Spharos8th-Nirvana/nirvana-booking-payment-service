package com.nirvana.bookingpayment.global.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty(name = "app.datasource.payment.enabled", havingValue = false, matchIfMissing = true)
public class SharedDataSourceConfig {

	@Bean
	static BeanFactoryPostProcessor paymentTransactionManagerAlias() {
		return beanFactory -> beanFactory.registerAlias("transactionManager", "paymentTransactionManager");
	}
}
