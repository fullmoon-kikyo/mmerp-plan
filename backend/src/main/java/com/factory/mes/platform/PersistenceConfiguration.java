package com.factory.mes.platform;

import javax.sql.DataSource;
import com.mybatisflex.core.datasource.FlexDataSource;
import com.zaxxer.hikari.HikariDataSource;
import com.mybatisflex.spring.boot.SqlSessionFactoryBeanCustomizer;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.support.JdbcTransactionManager;

/** One Spring-managed transaction manager for both JDBC and MyBatis on the same DataSource. */
@Configuration
@EnableConfigurationProperties(DataSourceProperties.class)
public class PersistenceConfiguration {
    @Bean(destroyMethod="close")
    @ConfigurationProperties("spring.datasource.hikari")
    HikariDataSource physicalDataSource(DataSourceProperties properties) {
        return properties.initializeDataSourceBuilder().type(HikariDataSource.class).build();
    }

    @Bean
    @Primary
    FlexDataSource dataSource(@Qualifier("physicalDataSource") DataSource physical) {
        // Flex otherwise wraps only the Mapper DataSource, making Spring JDBC use a different transaction resource.
        return new FlexDataSource("primary", physical);
    }

    @Bean
    JdbcTransactionManager transactionManager(DataSource dataSource) {
        return new JdbcTransactionManager(dataSource);
    }

    @Bean
    SqlSessionFactoryBeanCustomizer springManagedMybatisTransactions() {
        return factory -> factory.setTransactionFactory(new SpringManagedTransactionFactory());
    }
}
