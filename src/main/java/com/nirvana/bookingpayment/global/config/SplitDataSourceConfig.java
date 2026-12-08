package com.nirvana.bookingpayment.global.config;

import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.boot.jpa.EntityManagerFactoryBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;

@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty(name = "app.datasource.payment.enabled")
class SplitDataSourceConfig {

	@Bean
	@Primary
	@ConfigurationProperties("spring.datasource")
	DataSourceProperties bookingDataSourceProperties() {
		return new DataSourceProperties();
	}

	@Bean
	@Primary
	DataSource bookingDataSource(@Qualifier("bookingDataSourceProperties") DataSourceProperties properties) {
		return properties.initializeDataSourceBuilder().build();
	}

	@Bean
	@ConfigurationProperties("app.datasource.payment")
	DataSourceProperties paymentDataSourceProperties() {
		return new DataSourceProperties();
	}

	@Bean
	DataSource paymentDataSource(@Qualifier("paymentDataSourceProperties") DataSourceProperties properties) {
		return properties.initializeDataSourceBuilder().build();
	}

	@Configuration(proxyBeanMethods = false)
	@ConditionalOnBooleanProperty(name = "app.datasource.payment.enabled")
	@EnableJpaRepositories(basePackages = {
		"com.nirvana.bookingpayment.booking.adapter.out.persistence",
		"com.nirvana.bookingpayment.global.outbox"
	})
	static class BookingJpaConfig {

		@Bean
		@Primary
		LocalContainerEntityManagerFactoryBean entityManagerFactory(EntityManagerFactoryBuilder builder,
			@Qualifier("bookingDataSource") DataSource dataSource) {
			return builder.dataSource(dataSource)
				.packages("com.nirvana.bookingpayment.booking.adapter.out.persistence",
					"com.nirvana.bookingpayment.global.outbox")
				.persistenceUnit("booking")
				.build();
		}

		@Bean
		@Primary
		JpaTransactionManager transactionManager(@Qualifier("entityManagerFactory") EntityManagerFactory factory) {
			return new JpaTransactionManager(factory);
		}
	}

	@Configuration(proxyBeanMethods = false)
	@ConditionalOnBooleanProperty(name = "app.datasource.payment.enabled")
	@EnableJpaRepositories(
		basePackages = "com.nirvana.bookingpayment.payment.adapter.out.persistence.repository",
		entityManagerFactoryRef = "paymentEntityManagerFactory",
		transactionManagerRef = "paymentTransactionManager")
	static class PaymentJpaConfig {

		@Bean
		LocalContainerEntityManagerFactoryBean paymentEntityManagerFactory(EntityManagerFactoryBuilder builder,
			@Qualifier("paymentDataSource") DataSource dataSource) {
			return builder.dataSource(dataSource)
				.packages("com.nirvana.bookingpayment.payment.adapter.out.persistence.entity")
				.persistenceUnit("payment")
				.build();
		}

		@Bean
		JpaTransactionManager paymentTransactionManager(
			@Qualifier("paymentEntityManagerFactory") EntityManagerFactory factory) {
			return new JpaTransactionManager(factory);
		}
	}
}
