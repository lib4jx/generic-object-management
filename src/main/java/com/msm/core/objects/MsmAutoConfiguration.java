package com.msm.core.objects;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.msm.core.action.executor.ActionExecutor;
import com.msm.core.action.executor.DefaultActionExecutor;
import com.msm.core.action.executor.DefaultAsyncExecutor;
import com.msm.core.action.hook.DefaultHookEngine;
import com.msm.core.action.hook.HookEngine;
import com.msm.core.action.transaction.TransactionHook;
import com.msm.core.dynamicquery.DefaultQueryService;
import com.msm.core.dynamicquery.ObjectQuery;
import com.msm.core.dynamicquery.command.DefaultDynamicDelete;
import com.msm.core.dynamicquery.command.DefaultDynamicInsert;
import com.msm.core.dynamicquery.command.DefaultDynamicUpdate;
import com.msm.core.dynamicquery.command.DynamicDelete;
import com.msm.core.dynamicquery.command.DynamicInsert;
import com.msm.core.dynamicquery.command.DynamicUpdate;
import com.msm.core.dynamicquery.internal.InternalFilterQuery;
import com.msm.core.dynamicquery.internal.InternalQueryService;
import com.msm.core.dynamicquery.query.DefaultFilterQuery;
import com.msm.core.dynamicquery.query.FilterQuery;
import com.msm.core.filter.AdvancedFilterService;
import com.msm.core.filter.DefaultPredicateFactory;
import com.msm.core.filter.EntityClassFactory;
import com.msm.core.objects.audit.AuditStrategy;
import com.msm.core.objects.audit.AuditStrategyResolverFactory;
import com.msm.core.objects.audit.DefaultAuditStrategy;
import com.msm.core.objects.audit.changelog.ChangeLogCollector;
import com.msm.core.objects.audit.changelog.ChangeLogDiff;
import com.msm.core.objects.audit.changelog.ChangeLogOutboxStore;
import com.msm.core.objects.audit.changelog.ChangeLogProperties;
import com.msm.core.objects.audit.changelog.ChangeLogRecorder;
import com.msm.core.objects.audit.changelog.ChangeLogRelay;
import com.msm.core.objects.audit.changelog.DefaultChangeLogRecorder;
import com.msm.core.objects.audit.changelog.ManualChangeLog;
import com.msm.core.objects.audit.changelog.UniqueConstraintColumns;
import com.msm.core.objects.cache.InMemoryCaches;
import com.msm.core.objects.cache.RedisCacheOperator;
import com.msm.core.objects.cache.RedisCacheOperatorService;
import com.msm.core.objects.config.DynamicRulesFactory;
import com.msm.core.objects.config.GenericObjectConfigProperties;
import com.msm.core.objects.config.IntegrationProperties;
import com.msm.core.objects.config.JsonMapperPreferenceCheck;
import com.msm.core.objects.config.ObjectBeanConfigInitializing;
import com.msm.core.objects.config.ObjectExportRegistry;
import com.msm.core.objects.config.ObjectImportRegistry;
import com.msm.core.objects.config.S3PropConfig;
import com.msm.core.objects.config.provider.ObjectMetadataProvider;
import com.msm.core.objects.connector.GenericObjectInternalService;
import com.msm.core.objects.connector.MasterDataApiService;
import com.msm.core.objects.controller.GenericObjectController;
import com.msm.core.objects.controller.InternalGenericObjectController;
import com.msm.core.objects.converter.CustomValueMappingStrategy;
import com.msm.core.objects.converter.DefaultCustomValueMappingStrategy;
import com.msm.core.objects.converter.MappingStrategyResolverFactory;
import com.msm.core.objects.dataexchange.exports.ExportConfigService;
import com.msm.core.objects.dataexchange.exports.ExportJobService;
import com.msm.core.objects.dataexchange.exports.ExportJobTransactionService;
import com.msm.core.objects.dataexchange.exports.excel.ExportExcelService;
import com.msm.core.objects.dataexchange.exports.excel.ExportExcelTemplateService;
import com.msm.core.objects.dataexchange.exports.excel.handler.ExportExcelHandler;
import com.msm.core.objects.dataexchange.imports.BatchImportService;
import com.msm.core.objects.dataexchange.imports.ImportConfigService;
import com.msm.core.objects.dataexchange.imports.ImportDetailsService;
import com.msm.core.objects.dataexchange.imports.ImportFileService;
import com.msm.core.objects.dataexchange.imports.ImportDataProcessor;
import com.msm.core.objects.dataexchange.imports.ImportErrorMessageResolver;
import com.msm.core.objects.dataexchange.imports.ImportErrorMessages;
import com.msm.core.objects.dataexchange.imports.ImportDataService;
import com.msm.core.objects.dataexchange.imports.ImportDataTransactionExecutor;
import com.msm.core.objects.dataexchange.imports.ImportErrorService;
import com.msm.core.objects.dataexchange.imports.ImportJobService;
import com.msm.core.objects.dataexchange.imports.ImportValidationService;
import com.msm.core.objects.dataexchange.imports.ReferenceProcessService;
import com.msm.core.objects.dataexchange.imports.config.ImportConfigLoader;
import com.msm.core.objects.dataexchange.imports.csv.CsvImportService;
import com.msm.core.objects.dataexchange.imports.csv.FileReaderService;
import com.msm.core.objects.dataexchange.imports.csv.handler.CsvImportHandlerService;
import com.msm.core.objects.dataexchange.imports.excel.ImportDataExecutor;
import com.msm.core.objects.dataexchange.imports.excel.ImportExcelService;
import com.msm.core.objects.dataexchange.imports.excel.handler.ImportExcelHandler;
import com.msm.core.objects.dataexchange.imports.reference.AttributeCodeReferenceResolver;
import com.msm.core.objects.dataexchange.imports.reference.AttributeReferenceResolver;
import com.msm.core.objects.dataexchange.imports.s3.ExcelOriginalMultipartAsyncService;
import com.msm.core.objects.dataexchange.imports.s3.S3FileUtils;
import com.msm.core.objects.handler.GenericObjectHandler;
import com.msm.core.objects.hook.GenericHookEvent;
import com.msm.core.objects.hook.system.SystemHookEvent;
import com.msm.core.objects.integration.ConnectorRequestClientRegistry;
import com.msm.core.objects.integration.DefaultRequestClient;
import com.msm.core.objects.integration.IntegrationClient;
import com.msm.core.objects.integration.IntegrationClientExchange;
import com.msm.core.objects.integration.RequestClient;
import com.msm.core.objects.integration.TokenRequestClientRegistry;
import com.msm.core.objects.integration.async.AsyncIntegrationDispatcher;
import com.msm.core.objects.integration.async.AsyncIntegrationHandler;
import com.msm.core.objects.integration.async.AsyncIntegrationHandlerRegistry;
import com.msm.core.objects.integration.async.AsyncIntegrationSweeper;
import com.msm.core.objects.integration.async.AsyncIntegrationWorker;
import com.msm.core.objects.integration.async.IntegrationCallRunner;
import com.msm.core.objects.integration.async.IntegrationOutcomeClassifier;
import com.msm.core.objects.integration.async.IntegrationTaskActionService;
import com.msm.core.objects.integration.async.IntegrationTaskGuard;
import com.msm.core.objects.integration.async.IntegrationTaskGuardedActionExecutor;
import com.msm.core.objects.integration.async.IntegrationTaskHandler;
import com.msm.core.objects.integration.async.IntegrationTaskStore;
import com.msm.core.objects.integration.async.OnAsyncIntegrationCondition;
import com.msm.core.objects.integration.async.RequestStartFilter;
import com.msm.core.objects.integration.auth.apikey.ApiKeyAuthProvider;
import com.msm.core.objects.integration.auth.apikey.ApiKeyQueryProvider;
import com.msm.core.objects.integration.auth.basic.BasicEncodedProvider;
import com.msm.core.objects.integration.auth.basic.BasicUsernamePasswordProvider;
import com.msm.core.objects.integration.auth.bearer.StaticBearerAuthProvider;
import com.msm.core.objects.integration.auth.common.AuthProvider;
import com.msm.core.objects.integration.auth.common.TokenProvider;
import com.msm.core.objects.integration.auth.oauth2.CachedOAuth2TokenProvider;
import com.msm.core.objects.integration.auth.oauth2.OAuth2AuthProvider;
import com.msm.core.objects.integration.auth.oauth2.password.CachedOAuth2PasswordTokenProvider;
import com.msm.core.objects.integration.auth.oauth2.password.OAuth2PasswordAuthProvider;
import com.msm.core.objects.integration.data.AsyncExecutorProperties;
import com.msm.core.objects.integration.data.retry.RetryDefaultProperties;
import com.msm.core.objects.integration.factory.AuthProviderFactory;
import com.msm.core.objects.integration.factory.RestClientFactory;
import com.msm.core.objects.integration.factory.TokenProviderFactory;
import com.msm.core.objects.integration.middleware.AuthMiddleware;
import com.msm.core.objects.integration.middleware.HttpMiddlewareChain;
import com.msm.core.objects.integration.middleware.Middleware;
import com.msm.core.objects.integration.middleware.TracingMiddleware;
import com.msm.core.objects.integration.retry.ExchangeRetryExecutor;
import com.msm.core.objects.integration.retry.HandleRequestRetryExecutor;
import com.msm.core.objects.integration.retry.RetryConfigResolver;
import com.msm.core.objects.integration.retry.RetryExecutor;
import com.msm.core.objects.logging.GenericBaseExceptionResolver;
import com.msm.core.objects.logging.IntegrationErrorResolver;
import com.msm.core.objects.logging.IntegrationLogWriter;
import com.msm.core.objects.logging.IntegrationLoggingAspect;
import com.msm.core.objects.logging.MdcTaskDecorator;
import com.msm.core.objects.repository.DefaultObjectQueryRepository;
import com.msm.core.objects.repository.DefaultRepositoryFactory;
import com.msm.core.objects.repository.InternalObjectQueryRepository;
import com.msm.core.objects.repository.ObjectQueryRepository;
import com.msm.core.objects.repository.RepositoryFactory;
import com.msm.core.objects.rules.GenericObjectRulesService;
import com.msm.core.objects.security.DefaultSecurityFieldResolver;
import com.msm.core.objects.security.SecurityFieldResolver;
import com.msm.core.objects.security.SecurityFieldResolverFactory;
import com.msm.core.objects.service.DefaultSoftDeleteFilter;
import com.msm.core.objects.schema.ObjectSchemaMapper;
import com.msm.core.objects.schema.ObjectSchemaService;
import com.msm.core.objects.service.GenericObjectMetadataService;
import com.msm.core.objects.service.GenericObjectService;
import com.msm.core.objects.service.IntegrationLogService;
import com.msm.core.objects.service.ObjectDependencyServiceImpl;
import com.msm.core.objects.service.PermissionService;
import com.msm.core.objects.service.PreprocessCustomFieldValueService;
import com.msm.core.objects.service.ValidateAndPopulateDataService;
import com.msm.core.objects.service.internal.InternalGenericObjectService;
import com.msm.core.objects.transaction.ObjectTransactionHook;
import com.msm.core.security.DataScopeConditionResolver;
import com.msm.core.security.DataScopeResolver;
import com.msm.core.security.SecurityCheckProvider;
import com.msm.core.security.SecurityConditionProvider;
import com.msm.core.strategy.StrategyResolver;
import com.msm.core.validate.attr.ValueValidationHandler;
import com.msm.core.validate.attr.rules.AttributeSimpleRule;
import com.msm.core.validate.validation.AttributeTypeValidator;
import com.msm.core.validate.validation.AttributeValidationSupport;
import com.msm.core.validate.validation.AttributeValidator;
import com.msm.core.validate.validation.CreateAttributeValidator;
import com.msm.core.validate.validation.DefaultAttributeValidator;
import com.msm.core.validate.validation.UpdateAttributeValidator;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import lombok.extern.slf4j.Slf4j;
import org.jooq.DSLContext;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.core.type.classreading.CachingMetadataReaderFactory;
import org.springframework.core.type.classreading.MetadataReaderFactory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.concurrent.DelegatingSecurityContextExecutor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.client.RestClient;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

@Slf4j
@AutoConfiguration
@EnableConfigurationProperties({
        GenericObjectConfigProperties.class,
        IntegrationProperties.class,
        ObjectImportRegistry.class,
        ObjectExportRegistry.class,
        S3PropConfig.class,
        ChangeLogProperties.class
})
public class MsmAutoConfiguration {

    private List<String> injectEntities(String packagePath) {
        List<String> entityClassNames = new ArrayList<>();
        try {
            ResourcePatternResolver resolver = new PathMatchingResourcePatternResolver(this.getClass().getClassLoader());
            MetadataReaderFactory readerFactory = new CachingMetadataReaderFactory(resolver);
            Resource[] resources = resolver.getResources("classpath*:" + packagePath);
            for (Resource resource : resources) {
                if (resource.isReadable()) {
                    var reader = readerFactory.getMetadataReader(resource);
                    if (reader.getAnnotationMetadata().hasAnnotation(Entity.class.getName())) {
                        entityClassNames.add(reader.getClassMetadata().getClassName());
                    }
                }
            }
        } catch (Exception e) {
            log.error(e.getMessage(), e);
        }

        return entityClassNames;
    }



    @Bean
    public BeanPostProcessor msmEntityManagerFactoryPostProcessor() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessBeforeInitialization(Object bean, String beanName) {
                if (bean instanceof LocalContainerEntityManagerFactoryBean emfBean) {
//                    List<String> entityClassNames = new ArrayList<>();
//                    try {
//                        ResourcePatternResolver resolver = new PathMatchingResourcePatternResolver(this.getClass().getClassLoader());
//                        MetadataReaderFactory readerFactory = new CachingMetadataReaderFactory(resolver);
//                        String packagePath = "com/msm/core/objects/entity/integration/**/*.class";
//                        Resource[] resources = resolver.getResources("classpath*:" + packagePath);
//                        for (Resource resource : resources) {
//                            if (resource.isReadable()) {
//                                var reader = readerFactory.getMetadataReader(resource);
//                                if (reader.getAnnotationMetadata().hasAnnotation(Entity.class.getName())) {
//                                    entityClassNames.add(reader.getClassMetadata().getClassName());
//                                }
//                            }
//                        }
//                    } catch (Exception e) {
//                        log.error(e.getMessage(), e);
//                    }
//
//                    if (!entityClassNames.isEmpty()) {
//                        emfBean.setPersistenceUnitPostProcessors(pui -> {
//                            for (String className : entityClassNames) {
//                                pui.addManagedClassName(className);
//                            }
//                        });
//                    }

                    List<String> entityClassNames = injectEntities("com/msm/core/objects/entity/**/*.class");
                    if (!entityClassNames.isEmpty()) {
                        emfBean.setPersistenceUnitPostProcessors(pui -> {
                            for (String className : entityClassNames) {
                                pui.addManagedClassName(className);
                            }
                        });
                    }
                }
                return bean;
            }
        };
    }

    @Bean
    public ImportConfigLoader yamlConfigLoader() {
        return new ImportConfigLoader();
    }

    @Bean(name = "hookTaskExecutor")
    @ConditionalOnMissingBean(name = "hookTaskExecutor")
    public Executor hookTaskExecutor(GenericObjectConfigProperties props) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(props.getExecutor().getCore());
        executor.setMaxPoolSize(props.getExecutor().getMax());
        executor.setThreadNamePrefix("HookTaskExecutor-");
        executor.setTaskDecorator(new MdcTaskDecorator());
        executor.initialize();
        return new DelegatingSecurityContextExecutor(executor);
    }

    @Bean(name = "dataExchangeTaskExecutor")
    @ConditionalOnMissingBean(name = "dataExchangeTaskExecutor")
    public Executor importExportDataTaskExecutor(GenericObjectConfigProperties props) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(props.getExecutor().getCore());
        executor.setMaxPoolSize(props.getExecutor().getMax());
        executor.setQueueCapacity(1000);
        executor.setThreadNamePrefix("dataExchangeTaskExecutor-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return new DelegatingSecurityContextExecutor(executor);
    }

    @Bean
    @ConditionalOnMissingBean
    public DataScopeResolver dataScopeResolver() {
        return new DataScopeConditionResolver();
    }

    @Bean
    @ConditionalOnMissingBean
    public SecurityConditionProvider securityConditionProvider(DataScopeResolver dataScopeResolver) {
        return new SecurityConditionProvider(dataScopeResolver);
    }

    @Bean(name = "defaultFilterQuery")
    @ConditionalOnMissingBean
    public FilterQuery defaultFilterQuery(
            DSLContext dslContext,
            SecurityConditionProvider securityConditionProvider) {
        return new DefaultFilterQuery(dslContext, securityConditionProvider);
    }

    @Bean(name = "internalFilterQuery")
    public FilterQuery internalFilterQuery(DSLContext dslContext) {
        return new InternalFilterQuery(dslContext);
    }

    @Bean(name = "dynamicInsert")
    @ConditionalOnMissingBean
    public DynamicInsert dynamicInsert(DSLContext dslContext) {
        return new DefaultDynamicInsert(dslContext);
    }

    @Bean(name = "dynamicUpdate")
    @ConditionalOnMissingBean
    public DynamicUpdate dynamicUpdate(DSLContext dslContext) {
        return new DefaultDynamicUpdate(dslContext);
    }

    @Bean(name = "dynamicDelete")
    @ConditionalOnMissingBean
    public DynamicDelete dynamicDelete(DSLContext dslContext, @Qualifier("dynamicUpdate") DynamicUpdate dynamicUpdate) {
        return new DefaultDynamicDelete(dslContext, dynamicUpdate);
    }

    @Bean("defaultQueryService")
    public ObjectQuery defaultQueryService(
            @Qualifier("defaultFilterQuery") FilterQuery defaultFilterQuery,
            @Qualifier("dynamicInsert") DynamicInsert dynamicInsert,
            @Qualifier("dynamicUpdate") DynamicUpdate dynamicUpdate,
            @Qualifier("dynamicDelete") DynamicDelete dynamicDelete) {
        return new DefaultQueryService(defaultFilterQuery, dynamicInsert, dynamicUpdate, dynamicDelete);
    }

    @Bean("internalQueryService")
    public ObjectQuery internalQueryService(
            @Qualifier("internalFilterQuery") FilterQuery internalFilterQuery,
            @Qualifier("dynamicInsert") DynamicInsert dynamicInsert,
            @Qualifier("dynamicUpdate") DynamicUpdate dynamicUpdate,
            @Qualifier("dynamicDelete") DynamicDelete dynamicDelete) {
        return new InternalQueryService(internalFilterQuery, dynamicInsert, dynamicUpdate, dynamicDelete);
    }

    @Bean
    @ConditionalOnMissingBean
    public JPAQueryFactory jpaQueryFactory(EntityManager entityManager) {
        return new JPAQueryFactory(entityManager);
    }

    @Bean
    @ConditionalOnMissingBean
    public EntityClassFactory entityClassFactory(EntityManager entityManager) {
        return new EntityClassFactory(entityManager);
    }

    @Bean
    @ConditionalOnMissingBean
    public AdvancedFilterService advancedFilterService(
            JPAQueryFactory queryFactory,
            EntityClassFactory entityClassFactory
    ) {
        return new AdvancedFilterService(
                queryFactory,
                new DefaultPredicateFactory(),
                entityClassFactory
        );
    }

    @Bean
    @ConditionalOnMissingBean
    public HookEngine hookEngine(@Qualifier("hookTaskExecutor") Executor hookTaskExecutor) {
        return new DefaultHookEngine(new DefaultAsyncExecutor(hookTaskExecutor));
    }

    /** With a connector in async mode, every generic write first goes through {@link IntegrationTaskGuard}. */
    @Bean
    @ConditionalOnMissingBean
    public ActionExecutor actionExecutor(HookEngine hookEngine, IntegrationTaskGuard integrationTaskGuard) {
        ActionExecutor executor = new DefaultActionExecutor(hookEngine);
        return integrationTaskGuard.isEnabled() ? new IntegrationTaskGuardedActionExecutor(executor, integrationTaskGuard) : executor;
    }

    @Bean(name = "attributeTypeValidator")
    @ConditionalOnMissingBean(name = "attributeTypeValidator")
    public AttributeValidator attributeTypeValidator() {
        return new AttributeTypeValidator();
    }

    @Bean(name = "attributeValidationSupport")
    @ConditionalOnMissingBean(name = "attributeValidationSupport")
    public AttributeValidationSupport attributeValidationSupport() {
        return new AttributeValidationSupport();
    }

    @Bean(name = "defaultAttributeValidator")
    @ConditionalOnMissingBean(name = "defaultAttributeValidator")
    public AttributeValidator defaultAttributeValidator(
            @Qualifier("attributeTypeValidator") AttributeValidator attributeTypeValidator) {
        return new DefaultAttributeValidator(attributeTypeValidator);
    }

    @Bean(name = "createAttributeValidator")
    @ConditionalOnMissingBean(name = "createAttributeValidator")
    public AttributeValidator createAttributeValidator(
            @Qualifier("attributeTypeValidator") AttributeValidator attributeTypeValidator,
            AttributeValidationSupport attributeValidationSupport) {
        return new CreateAttributeValidator(attributeTypeValidator, attributeValidationSupport);
    }

    @Bean(name = "updateAttributeValidator")
    @ConditionalOnMissingBean(name = "updateAttributeValidator")
    public AttributeValidator updateAttributeValidator(
            @Qualifier("attributeTypeValidator") AttributeValidator attributeTypeValidator,
            AttributeValidationSupport attributeValidationSupport
    ) {
        return new UpdateAttributeValidator(attributeTypeValidator, attributeValidationSupport);
    }

    @Bean(name = "validateAndPopulateDataService")
    @ConditionalOnMissingBean
    public ValidateAndPopulateDataService validateAndPopulateDataService(
            @Qualifier("createAttributeValidator") AttributeValidator createAttributeValidator,
            @Qualifier("updateAttributeValidator") AttributeValidator updateAttributeValidator) {
        return new ValidateAndPopulateDataService(createAttributeValidator, updateAttributeValidator);
    }

    @Bean
    @ConditionalOnMissingBean
    public DynamicRulesFactory dynamicRulesFactory(ApplicationContext applicationContext) {
        return new DynamicRulesFactory(applicationContext);
    }

    @Bean
    @ConditionalOnMissingBean
    public JsonMapperPreferenceCheck jsonMapperPreferenceCheck(Environment environment) {
        return new JsonMapperPreferenceCheck(environment);
    }

    @Bean
    @ConditionalOnMissingBean
    public ObjectBeanConfigInitializing objectBeanConfigInitializing(ApplicationContext applicationContext,
                                                                ObjectProvider<ValueValidationHandler> valueValidationHandlers,
                                                                ObjectProvider<AttributeSimpleRule> attributeSimpleRules,
                                                                ObjectProvider<TransactionHook> transactionHooks,
                                                                ObjectProvider<ObjectMetadataProvider> objectMetadataContexts) {

        return new ObjectBeanConfigInitializing(
                applicationContext,
                valueValidationHandlers,
                attributeSimpleRules,
                transactionHooks,
                objectMetadataContexts
        );
    }

    @Bean
    @ConditionalOnMissingBean
    public DefaultSoftDeleteFilter defaultSoftDeleteFilter(EntityClassFactory entityClassFactory) {
        return new DefaultSoftDeleteFilter(entityClassFactory);
    }

    @Bean
    @ConditionalOnMissingBean
    public GenericHookEvent genericHookEvent(
            @Qualifier("defaultAttributeValidator") AttributeValidator defaultAttributeValidator,
            GenericObjectMetadataService genericObjectMetadataService) {
        return new GenericHookEvent(defaultAttributeValidator, genericObjectMetadataService);
    }

    @Bean
    @ConditionalOnMissingBean
    public ObjectDependencyServiceImpl objectDependencyService(
            @Qualifier("internalObjectQueryRepository") ObjectQueryRepository internalObjectQueryRepository,
            MasterDataApiService masterDataApiService
    ) {
        return new ObjectDependencyServiceImpl(internalObjectQueryRepository, masterDataApiService);
    }

    @Bean
    @ConditionalOnMissingBean
    public SystemHookEvent systemHookEvent(
            GenericObjectMetadataService genericObjectMetadataService,
            ValidateAndPopulateDataService validateAndPopulateDataService
    ) {
        return new SystemHookEvent(genericObjectMetadataService, validateAndPopulateDataService);
    }

    @Bean
    @ConditionalOnMissingBean
    public RepositoryFactory repositoryFactory(List<JpaRepository<?, ?>> repositories, ListableBeanFactory beanFactory) {
        return new DefaultRepositoryFactory(repositories, beanFactory);
    }

    @Bean
    @ConditionalOnMissingBean
    public GenericObjectRulesService genericObjectRulesService(DynamicRulesFactory rulesFactory) {
        return new GenericObjectRulesService(rulesFactory);
    }

    @Bean
    public GenericObjectMetadataService genericObjectMetadataService(DSLContext dslContext) {
        return new GenericObjectMetadataService(dslContext);
    }

    @Bean
    @ConditionalOnMissingBean
    public AuditStrategy defaultAuditStrategy() {
        return new DefaultAuditStrategy();
    }

    @Bean
    @ConditionalOnMissingBean
    public AuditStrategyResolverFactory auditStrategyRegistry(List<AuditStrategy> auditStrategies, AuditStrategy defaultAuditStrategy) {
        return new AuditStrategyResolverFactory(auditStrategies, defaultAuditStrategy);
    }

    @Bean
    @ConditionalOnMissingBean
    public CustomValueMappingStrategy defaultObjectMappingStrategy() {
        return new DefaultCustomValueMappingStrategy();
    }

    @Bean
    @ConditionalOnMissingBean
    public MappingStrategyResolverFactory objectMappingStrategyFactory(List<CustomValueMappingStrategy> objectMappingStrategies, CustomValueMappingStrategy defaultCustomValueMappingStrategy) {
        return new MappingStrategyResolverFactory(objectMappingStrategies, defaultCustomValueMappingStrategy);
    }

    @Bean
    @ConditionalOnMissingBean
    public ChangeLogOutboxStore changeLogOutboxStore(DSLContext dslContext) {
        return new ChangeLogOutboxStore(dslContext);
    }

    @Bean
    @ConditionalOnMissingBean
    public ChangeLogCollector changeLogCollector(ChangeLogOutboxStore changeLogOutboxStore) {
        return new ChangeLogCollector(changeLogOutboxStore);
    }

    @Bean
    @ConditionalOnMissingBean
    public ChangeLogRecorder changeLogRecorder(ChangeLogProperties changeLogProperties, ChangeLogCollector changeLogCollector) {
        return new DefaultChangeLogRecorder(changeLogProperties, changeLogCollector, new ChangeLogDiff());
    }

    @Bean
    @ConditionalOnMissingBean
    public ManualChangeLog manualChangeLog(ChangeLogRecorder changeLogRecorder,
                                           GenericObjectMetadataService genericObjectMetadataService) {
        return new ManualChangeLog(changeLogRecorder, genericObjectMetadataService);
    }

    @Bean
    @ConditionalOnMissingBean
    public UniqueConstraintColumns uniqueConstraintColumns(DSLContext dslContext) {
        return new UniqueConstraintColumns(dslContext);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "objects.change-log", name = "enabled", havingValue = "true")
    public ChangeLogRelay changeLogRelay(ChangeLogOutboxStore changeLogOutboxStore,
                                         ChangeLogProperties changeLogProperties,
                                         GenericObjectConfigProperties genericObjectConfigProperties,
                                         RestClient.Builder restClientBuilder) {
        return new ChangeLogRelay(changeLogOutboxStore, changeLogProperties, genericObjectConfigProperties, restClientBuilder.build());
    }

    @Bean("objectQueryRepository")
    public ObjectQueryRepository defaultObjectQueryRepository(
            @Qualifier("defaultQueryService") ObjectQuery defaultQueryService,
            @Qualifier("internalQueryService") ObjectQuery internalQueryService,
            GenericObjectMetadataService genericObjectMetadataService,
            StrategyResolver<String, AuditStrategy> auditStrategyFactory,
            StrategyResolver<String, CustomValueMappingStrategy> objectMappingStrategyFactory,
            ChangeLogRecorder changeLogRecorder,
            UniqueConstraintColumns uniqueConstraintColumns
    ) {
        return new DefaultObjectQueryRepository(defaultQueryService, genericObjectMetadataService, auditStrategyFactory,
                objectMappingStrategyFactory, changeLogRecorder, internalQueryService, uniqueConstraintColumns);
    }

    @Bean("internalObjectQueryRepository")
    public ObjectQueryRepository internalObjectQueryRepository(
            @Qualifier("internalQueryService") ObjectQuery internalQueryService,
            GenericObjectMetadataService genericObjectMetadataService,
            StrategyResolver<String, AuditStrategy> auditStrategyFactory,
            StrategyResolver<String, CustomValueMappingStrategy> objectMappingStrategyFactory,
            ChangeLogRecorder changeLogRecorder,
            UniqueConstraintColumns uniqueConstraintColumns
    ) {
        return new InternalObjectQueryRepository(internalQueryService, genericObjectMetadataService, auditStrategyFactory,
                objectMappingStrategyFactory, changeLogRecorder, uniqueConstraintColumns);
    }

    @Bean
    @ConditionalOnMissingBean
    public GenericObjectHandler genericObjectExecutor(
            @Qualifier("objectQueryRepository") ObjectQueryRepository objectQueryRepository,
            @Qualifier("internalObjectQueryRepository") ObjectQueryRepository internalObjectQueryRepository) {
        return new GenericObjectHandler(objectQueryRepository, internalObjectQueryRepository);
    }

    @Bean
    @ConditionalOnMissingBean
    public PreprocessCustomFieldValueService preprocessCustomFieldValueService() {
        return new PreprocessCustomFieldValueService();
    }

    @Bean
    @ConditionalOnMissingBean
    public ObjectTransactionHook objectTransactionHook() {
        return new ObjectTransactionHook();
    }

    @Bean
    @ConditionalOnMissingBean
    public GenericObjectService genericObjectService(ActionExecutor actionExecutor) {
        return new GenericObjectService(actionExecutor);
    }

    @Bean
    public GenericObjectController genericObjectController(GenericObjectService service, GenericObjectMetadataService genericObjectMetadataService) {
        return new GenericObjectController(service, genericObjectMetadataService);
    }

    @Bean
    @ConditionalOnMissingBean
    public InternalGenericObjectService internalGenericObjectService(ActionExecutor actionExecutor) {
        return new InternalGenericObjectService(actionExecutor);
    }

    @Bean
    @ConditionalOnMissingBean
    public ObjectSchemaMapper objectSchemaMapper() {
        return new ObjectSchemaMapper();
    }

    @Bean
    @ConditionalOnMissingBean
    public ObjectSchemaService objectSchemaService(EntityManager entityManager, ObjectSchemaMapper objectSchemaMapper) {
        return new ObjectSchemaService(entityManager, objectSchemaMapper);
    }

    @Bean
    public InternalGenericObjectController internalGenericObjectController(InternalGenericObjectService internalGenericObjectService,
                                                                           GenericObjectMetadataService genericObjectMetadataService,
                                                                           ObjectSchemaService objectSchemaService) {
        return new InternalGenericObjectController(internalGenericObjectService, genericObjectMetadataService, objectSchemaService);
    }

    @Bean
    @ConditionalOnMissingBean
    public ObjectMetadataProvider objectMetadataProvider(GenericObjectMetadataService genericObjectMetadataService) {
        return new ObjectMetadataProvider(genericObjectMetadataService);
    }

    @Bean
    @ConditionalOnMissingBean
    public MasterDataApiService masterDataApiService(@Qualifier("internalRestClient") RestClient restClient) {
        return new MasterDataApiService(restClient);
    }

    @Bean("internalRestClient")
    @ConditionalOnMissingBean
    @Qualifier("internalRestClient")
    public RestClient internalRestClient(RestClient.Builder builder) {
        return builder.build();
    }

    @Bean(name = "internalRequestClient")
    @ConditionalOnMissingBean
    @Qualifier("internalRequestClient")
    RequestClient internalRequestClient(@Qualifier("internalRestClient") RestClient restClient) {
        return new DefaultRequestClient(restClient);
    }

    @Bean("integrationRestClient")
    @Qualifier("integrationRestClient")
    public RestClient integrationRestClient(RestClient.Builder builder) {
        return builder.build();
    }

    @Bean(name = "integrationRequestClient")
    @Qualifier("integrationRequestClient")
    RequestClient integrationRequestClient(@Qualifier("integrationRestClient") RestClient restClient) {
        return new DefaultRequestClient(restClient);
    }



    @Bean
    public AuthProvider apiKeyAuthProvider() {
        return new ApiKeyAuthProvider();
    }

    @Bean
    public AuthProvider apiKeyQueryProvider() {
        return new ApiKeyQueryProvider();
    }

    @Bean
    public AuthProvider basicEncodedProvider() {
        return new BasicEncodedProvider();
    }

    @Bean
    public AuthProvider basicUsernamePasswordProvider() {
        return new BasicUsernamePasswordProvider();
    }

    @Bean
    public StaticBearerAuthProvider staticBearerAuthProvider() {
        return new StaticBearerAuthProvider();
    }

    @Bean
    public AuthProvider oAuth2AuthProvider(TokenProviderFactory tokenProviderFactory) {
        return new OAuth2AuthProvider(tokenProviderFactory);
    }

    @Bean
    public AuthProvider oAuth2PasswordAuthProvider(TokenProviderFactory tokenProviderFactory) {
        return new OAuth2PasswordAuthProvider(tokenProviderFactory);
    }

    @Bean
    public AuthProviderFactory authProviderRegistry(List<AuthProvider> authProviders) {
        return new AuthProviderFactory(authProviders);
    }

    @Bean
    AuthMiddleware authMiddleware(AuthProviderFactory authProviderFactory) {
        return new AuthMiddleware(authProviderFactory);
    }

    @Bean
    public TokenProvider cachedOAuth2TokenManager(
            TokenRequestClientRegistry tokenRequestClientRegistry,
            @Qualifier("handleRequestRetry") RetryExecutor handleRequestRetry,
            IntegrationProperties integrationProperties,
            @Qualifier("redisCacheOperatorService") RedisCacheOperator redisCacheOperator
    ) {
        return new CachedOAuth2TokenProvider(tokenRequestClientRegistry, handleRequestRetry, integrationProperties, redisCacheOperator);
    }

    @Bean
    public TokenProvider cachedOAuth2PasswordTokenManager(
            TokenRequestClientRegistry tokenRequestClientRegistry,
            @Qualifier("handleRequestRetry") RetryExecutor handleRequestRetry,
            IntegrationProperties integrationProperties,
            @Qualifier("redisCacheOperatorService") RedisCacheOperator redisCacheOperator
    ) {
        return new CachedOAuth2PasswordTokenProvider(tokenRequestClientRegistry, handleRequestRetry, integrationProperties, redisCacheOperator);
    }

    @Bean
    public TokenProviderFactory tokenProviderRegistry(List<TokenProvider> providers) {
        return new TokenProviderFactory(providers);
    }




    @Bean
    @ConditionalOnMissingBean
    TracingMiddleware tracingMiddleware(IntegrationLogService integrationLogService) {
        return new TracingMiddleware(integrationLogService);
    }

    @Bean
    @ConditionalOnMissingBean
    RetryConfigResolver retryConfigResolver(IntegrationProperties properties) {
        return new RetryConfigResolver(properties, new RetryDefaultProperties());
    }

    @Bean("handleRequestRetry")
    RetryExecutor handleRequestRetry(RetryConfigResolver retryConfigResolver) {
        return new HandleRequestRetryExecutor(retryConfigResolver);
    }

    @Bean("exchangeRetryExecutor")
    RetryExecutor exchangeRetryExecutor(RetryConfigResolver retryConfigResolver) {
        return new ExchangeRetryExecutor(retryConfigResolver);
    }

    @Bean
    @ConditionalOnMissingBean
    HttpMiddlewareChain chain(List<Middleware> middlewares) {
        return new HttpMiddlewareChain(middlewares);
    }

    @Bean
    @ConditionalOnMissingBean
    public RestClientFactory restClientFactory(RestClient.Builder builder) {
        return new RestClientFactory(builder);
    }

    /** A token call client per OAuth2 connector, with its {@code auth.properties} timeouts. */
    @Bean
    @ConditionalOnMissingBean
    public TokenRequestClientRegistry tokenRequestClientRegistry(
            IntegrationProperties integrationProperties,
            RestClientFactory restClientFactory) {
        return new TokenRequestClientRegistry(integrationProperties, restClientFactory);
    }

    /** A client per connector with a {@code timeout} block, the shared {@code integrationRequestClient} otherwise. */
    @Bean
    @ConditionalOnMissingBean
    public ConnectorRequestClientRegistry connectorRequestClientRegistry(
            IntegrationProperties integrationProperties,
            @Qualifier("integrationRequestClient") RequestClient requestClient,
            RestClientFactory restClientFactory) {
        return new ConnectorRequestClientRegistry(integrationProperties, requestClient, restClientFactory);
    }

    @Bean
    @ConditionalOnMissingBean
    public IntegrationClientExchange integrationClientExchange(
            ConnectorRequestClientRegistry connectorRequestClientRegistry,
            HttpMiddlewareChain chain,
            @Qualifier("handleRequestRetry") RetryExecutor handleRequestRetry,
            @Qualifier("exchangeRetryExecutor") RetryExecutor exchangeRetryExecutor) {
        return new IntegrationClientExchange(connectorRequestClientRegistry, chain, handleRequestRetry, exchangeRetryExecutor);
    }

    //============ Async integration task ===========

    @Bean
    @ConditionalOnMissingBean
    public IntegrationTaskStore integrationTaskStore(DSLContext dslContext) {
        return new IntegrationTaskStore(dslContext);
    }

    /** Does nothing (no query) while no connector has {@code async.enabled}. */
    @Bean
    @ConditionalOnMissingBean
    public IntegrationTaskGuard integrationTaskGuard(IntegrationTaskStore integrationTaskStore,
                                                     IntegrationProperties integrationProperties) {
        return new IntegrationTaskGuard(integrationTaskStore, integrationProperties.hasAsyncConnector());
    }

    /** Bounded; full: the task is FAILED (not run by the caller). Carries the security context of the user. */
    @Bean(name = "integrationTaskExecutor")
    @ConditionalOnMissingBean(name = "integrationTaskExecutor")
    public Executor integrationTaskExecutor(IntegrationProperties integrationProperties) {
        AsyncExecutorProperties props = integrationProperties.getAsyncExecutor();
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(props.getMaxConcurrency());
        executor.setMaxPoolSize(props.getMaxConcurrency());
        executor.setQueueCapacity(props.getQueueCapacity());
        executor.setThreadNamePrefix("IntegrationTaskExecutor-");
        executor.setTaskDecorator(new MdcTaskDecorator());
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return new DelegatingSecurityContextExecutor(executor);
    }

    @Bean
    @ConditionalOnMissingBean
    public IntegrationOutcomeClassifier integrationOutcomeClassifier() {
        return new IntegrationOutcomeClassifier();
    }

    @Bean
    @ConditionalOnMissingBean
    public IntegrationCallRunner integrationCallRunner(IntegrationOutcomeClassifier integrationOutcomeClassifier) {
        return new IntegrationCallRunner(integrationOutcomeClassifier);
    }

    @Bean
    @ConditionalOnMissingBean
    public AsyncIntegrationWorker asyncIntegrationWorker(
            @Qualifier("integrationTaskExecutor") Executor integrationTaskExecutor,
            IntegrationClient integrationClient,
            IntegrationCallRunner integrationCallRunner,
            IntegrationTaskStore integrationTaskStore,
            PlatformTransactionManager transactionManager) {
        return new AsyncIntegrationWorker(integrationTaskExecutor, integrationClient, integrationCallRunner,
                integrationTaskStore, transactionManager);
    }

    /** First in the servlet filter chain: when the request arrived, for {@code async.request-budget-ms} (2.7.8). */
    @Bean
    @ConditionalOnMissingBean(name = "requestStartFilterRegistration")
    public FilterRegistrationBean<RequestStartFilter> requestStartFilterRegistration() {
        FilterRegistrationBean<RequestStartFilter> registration = new FilterRegistrationBean<>(new RequestStartFilter());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    @Bean
    @ConditionalOnMissingBean
    public AsyncIntegrationDispatcher asyncIntegrationDispatcher(
            IntegrationProperties integrationProperties,
            IntegrationClient integrationClient,
            IntegrationCallRunner integrationCallRunner,
            IntegrationTaskStore integrationTaskStore,
            AsyncIntegrationWorker asyncIntegrationWorker,
            PlatformTransactionManager transactionManager) {
        return new AsyncIntegrationDispatcher(integrationProperties, integrationClient, integrationCallRunner,
                integrationTaskStore, asyncIntegrationWorker, transactionManager);
    }

    @Bean
    @ConditionalOnMissingBean
    public AsyncIntegrationHandlerRegistry asyncIntegrationHandlerRegistry(
            ObjectProvider<AsyncIntegrationHandler<?, ?>> asyncIntegrationHandlers) {
        return new AsyncIntegrationHandlerRegistry(() -> asyncIntegrationHandlers.orderedStream().toList());
    }

    @Bean
    @ConditionalOnMissingBean
    @Conditional(OnAsyncIntegrationCondition.class)
    public AsyncIntegrationSweeper asyncIntegrationSweeper(
            IntegrationTaskStore integrationTaskStore,
            AsyncIntegrationHandlerRegistry asyncIntegrationHandlerRegistry,
            IntegrationCallRunner integrationCallRunner,
            IntegrationProperties integrationProperties,
            PlatformTransactionManager transactionManager) {
        return new AsyncIntegrationSweeper(integrationTaskStore, asyncIntegrationHandlerRegistry, integrationCallRunner,
                integrationProperties.getAsyncExecutor(), transactionManager);
    }

    @Bean
    @ConditionalOnMissingBean
    public IntegrationTaskActionService integrationTaskActionService(
            IntegrationTaskStore integrationTaskStore,
            AsyncIntegrationHandlerRegistry asyncIntegrationHandlerRegistry,
            IntegrationCallRunner integrationCallRunner,
            ManualChangeLog manualChangeLog) {
        return new IntegrationTaskActionService(integrationTaskStore, asyncIntegrationHandlerRegistry,
                integrationCallRunner, manualChangeLog);
    }

    @Bean
    @ConditionalOnMissingBean
    public IntegrationTaskHandler integrationTaskHandler(IntegrationTaskActionService integrationTaskActionService) {
        return new IntegrationTaskHandler(integrationTaskActionService);
    }

    @Bean
    @ConditionalOnMissingBean
    public IntegrationClient integrationClient(
            IntegrationProperties integrationProperties,
            IntegrationClientExchange integrationClientExchange) {
        return new IntegrationClient(integrationProperties, integrationClientExchange);
    }

    @Bean
    @ConditionalOnMissingBean
    public IntegrationLogService integrationService(
            ActionExecutor actionExecutor
    ) {
        return new IntegrationLogService(actionExecutor);
    }

    @Bean
    @ConditionalOnMissingBean
    public CacheManager cacheManager() {
        CaffeineCacheManager cacheManager = new CaffeineCacheManager();
        cacheManager.registerCustomCache("IntegrationTokenCache", Caffeine.newBuilder()
                .maximumSize(1000)
                .build());
        return cacheManager;
    }

    @Bean
    @ConditionalOnMissingBean
    public InMemoryCaches inMemoryCaches(CacheManager cacheManager) {
        return new InMemoryCaches(cacheManager);
    }



    //============ Import ===========

    @Bean("importValidationService0")
    public com.msm.core.objects.dataexchange.imports.validation.ImportValidationService importValidationService0(
            @Qualifier("createAttributeValidator") AttributeValidator createAttributeValidator,
            @Qualifier("updateAttributeValidator") AttributeValidator updateAttributeValidator
    ) {
        return new com.msm.core.objects.dataexchange.imports.validation.ImportValidationService(
                createAttributeValidator,
                updateAttributeValidator
        );
    }


    @Bean("referenceProcessService")
    public ReferenceProcessService referenceProcessService(
            ActionExecutor actionExecutor,
            ImportConfigService importConfigService,
            ImportJobService importJobService
    ) {
        return new ReferenceProcessService(
                actionExecutor,
                importConfigService,
                importJobService
        );
    }

    @Bean("batchProcessingService")
    public ImportValidationService batchProcessingService(
            @Qualifier("importValidationService0") com.msm.core.objects.dataexchange.imports.validation.ImportValidationService importValidationService0,
            ActionExecutor actionExecutor,
            @Qualifier("internalObjectQueryRepository") ObjectQueryRepository internalObjectQueryRepository,
            ImportConfigService importConfigService,
            ImportJobService importJobService
    ) {
        return new ImportValidationService(
                importValidationService0,
                actionExecutor,
                internalObjectQueryRepository,
                importConfigService,
                importJobService
        );
    }



    @Bean("importService")
    public CsvImportService importService(
            BatchImportService batchImportService,
            @Qualifier("internalObjectQueryRepository") ObjectQueryRepository internalObjectQueryRepository,
            ActionExecutor actionExecutor,
            ReferenceProcessService referenceProcessService,
            S3FileUtils s3FileUtils,
            ImportConfigService importConfigService
    ) {
        return new CsvImportService(
                batchImportService,
                internalObjectQueryRepository,
                actionExecutor,
                referenceProcessService,
                s3FileUtils,
                importConfigService
        );
    }


    @Bean("fileReaderService")
    public FileReaderService fileReaderService(
            ActionExecutor actionExecutor
    ) {
        return new FileReaderService(
                actionExecutor
        );
    }

    @Bean("csvImportHandlerService")
    public CsvImportHandlerService csvImportHandlerService(
            ImportValidationService processValidationBatch,
            FileReaderService fileReaderService,
            AttributeReferenceResolver attributeReferenceResolver,
            ImportConfigService importConfigService
    ) {
        return new CsvImportHandlerService(
                processValidationBatch,
                fileReaderService,
                attributeReferenceResolver,
                importConfigService
        );
    }

    @Bean("attributeReferenceResolverService")
    public AttributeCodeReferenceResolver attributeReferenceResolverService(
            GenericObjectInternalService genericObjectInternalService,
            @Qualifier("internalObjectQueryRepository") ObjectQueryRepository internalObjectQueryRepository,
            ImportConfigService importConfigService
    ) {
        return new AttributeCodeReferenceResolver(
                genericObjectInternalService,
                internalObjectQueryRepository,
                importConfigService
        );
    }


    @Bean("typeAndCodeReferenceResolver")
    public AttributeReferenceResolver typeAndCodeReferenceResolver(
            GenericObjectInternalService genericObjectInternalService,
            @Qualifier("internalObjectQueryRepository") ObjectQueryRepository internalObjectQueryRepository,
            ImportConfigService importConfigService
    ) {
        return new AttributeReferenceResolver(
                genericObjectInternalService,
                internalObjectQueryRepository,
                importConfigService
        );
    }


    @Bean("importConfigService")
    public ImportConfigService importConfigService(
            ObjectImportRegistry objectImportRegistry
    ) {
        ImportConfigService importConfigService = new ImportConfigService(
                objectImportRegistry
        );
        // fail at startup on unknown or circular imports.objects.*.depends-on
        importConfigService.validate();
        return importConfigService;
    }

    @Bean("exportConfigService")
    public ExportConfigService exportConfigService(
            ObjectExportRegistry objectExportRegistry
    ) {
        return new ExportConfigService(
                objectExportRegistry
        );
    }


    @Bean("s3Client")
    @ConditionalOnMissingBean
    @Qualifier("s3Client")
    public S3Client s3Client() {
        return S3Client.create();
    }


    @Bean("excelOriginalMultipartAsyncService")
    public ExcelOriginalMultipartAsyncService excelOriginalMultipartAsyncService(
            GenericObjectInternalService genericObjectInternalService,
            @Qualifier("internalObjectQueryRepository") ObjectQueryRepository internalObjectQueryRepository,
            S3Client s3Client,
            S3FileUtils s3FileUtils,
            ImportConfigService importConfigService
    ) {
        return new ExcelOriginalMultipartAsyncService(
                genericObjectInternalService,
                internalObjectQueryRepository,
                s3Client,
                s3FileUtils,
                importConfigService
        );
    }

    @Bean("importDataExecutor")
    public ImportDataExecutor importDataExecutor(
            ActionExecutor actionExecutor
    ) {
        return new ImportDataExecutor(actionExecutor);
    }

    //Excel
    @Bean("excelImportService")
    public ImportExcelService excelImportService(
            @Qualifier("internalObjectQueryRepository") ObjectQueryRepository internalObjectQueryRepository,
            ActionExecutor actionExecutor,
            GenericObjectConfigProperties config,
            ReferenceProcessService referenceProcessService,
            ExcelOriginalMultipartAsyncService excelOriginalMultipartAsyncService,
            S3FileUtils s3FileUtils,
            ImportConfigService importConfigService,
            ImportDataExecutor importDataExecutor,
            ImportJobService importJobService,
            ImportErrorService importErrorService,
            ImportErrorMessages importErrorMessages
    ) {
        return new ImportExcelService(
                internalObjectQueryRepository,
                actionExecutor,
                referenceProcessService,
                excelOriginalMultipartAsyncService,
                s3FileUtils,
                importConfigService,
                importDataExecutor,
                importJobService,
                importErrorService,
                importErrorMessages
        );
    }

    @Bean("importFileService")
    public ImportFileService importFileService(
            @Qualifier("internalObjectQueryRepository") ObjectQueryRepository internalObjectQueryRepository,
            ActionExecutor actionExecutor,
            ImportConfigService importConfigService,
            ImportJobService importJobService,
            FileReaderService fileReaderService,
            S3FileUtils s3FileUtils
    ) {
        return new ImportFileService(
                internalObjectQueryRepository,
                actionExecutor,
                importConfigService,
                importJobService,
                fileReaderService,
                s3FileUtils
        );
    }

    @Bean("importDetailsService")
    public ImportDetailsService importDetailsService(
            ActionExecutor actionExecutor,
            @Qualifier("internalObjectQueryRepository") ObjectQueryRepository internalObjectQueryRepository,
            ImportConfigService importConfigService,
            ImportJobService importJobService,
            PlatformTransactionManager transactionManager
    ) {
        return new ImportDetailsService(
                actionExecutor,
                internalObjectQueryRepository,
                importConfigService,
                importJobService,
                transactionManager
        );
    }

    @Bean("excelImportHandlerService")
    public ImportExcelHandler excelImportHandlerService(
            ImportValidationService processValidationBatch,
            FileReaderService fileReaderService,
            AttributeReferenceResolver attributeReferenceResolver,
            ImportConfigService importConfigService,
            ImportDataService importDataService
    ) {
        return new ImportExcelHandler(
                processValidationBatch,
                fileReaderService,
                attributeReferenceResolver,
                importConfigService,
                importDataService
        );
    }

    @Bean("exportExcelHandlerService")
    public ExportExcelHandler exportExcelHandlerService(
    ) {
        return new ExportExcelHandler();
    }

    @Bean("excelTemplateService")
    public ExportExcelTemplateService excelTemplateService(
            S3Client s3Client,
            ActionExecutor actionExecutor
    ) {
        return new ExportExcelTemplateService(
                s3Client,
                actionExecutor
        );
    }

    @Bean("exportJobTransactionService")
    public ExportJobTransactionService exportJobTransactionService(
            @Qualifier("internalObjectQueryRepository") ObjectQueryRepository internalObjectQueryRepository
    ) {
        return new ExportJobTransactionService(
                internalObjectQueryRepository
        );
    }

    @Bean("exportExcelService")
    public ExportExcelService exportExcelService(
            ExportExcelTemplateService exportExcelTemplateService,
            @Qualifier("internalObjectQueryRepository") ObjectQueryRepository internalObjectQueryRepository,
            S3Client s3Client,
            S3FileUtils s3FileUtils,
            ActionExecutor actionExecutor,
            ExportJobTransactionService exportJobTransactionService,
            ExportConfigService exportConfigService
    ) {
        return new ExportExcelService(
                exportExcelTemplateService,
                internalObjectQueryRepository,
                s3Client,
                s3FileUtils,
                actionExecutor,
                exportJobTransactionService,
                exportConfigService
        );
    }


    @Bean("s3FileUtils")
    public S3FileUtils s3FileUtils(
            S3Presigner s3Presigner,
            S3PropConfig s3PropConfig
    ) {
        return new S3FileUtils(
                s3Presigner,
                s3PropConfig
        );
    }

    @Bean("importJobService")
    public ImportJobService importJobService(
            @Qualifier("internalObjectQueryRepository") ObjectQueryRepository internalObjectQueryRepository,
            S3FileUtils s3FileUtils
    ) {
        return new ImportJobService(
                internalObjectQueryRepository,
                s3FileUtils
        );
    }

    @ConditionalOnMissingBean
    @Bean("exportJobService")
    public ExportJobService exportJobService(
            @Qualifier("internalObjectQueryRepository") ObjectQueryRepository internalObjectQueryRepository,
            ExportExcelService exportExcelService,
            S3FileUtils s3FileUtils
    ) {
        return new ExportJobService(
                internalObjectQueryRepository,
                exportExcelService,
                s3FileUtils
        );
    }

    @Bean("importErrorService")
    public ImportErrorService importErrorService(
            @Qualifier("internalObjectQueryRepository") ObjectQueryRepository internalObjectQueryRepository
    ) {
        return new ImportErrorService(internalObjectQueryRepository);
    }

    @Bean("batchImportService")
    public BatchImportService batchImportService(
            @Qualifier("internalObjectQueryRepository") ObjectQueryRepository internalObjectQueryRepository,
            ImportErrorService importErrorService,
            ImportConfigService importConfigService,
            ImportDataExecutor importDataExecutor
    ) {
        return new BatchImportService(
                importErrorService,
                internalObjectQueryRepository,
                importConfigService,
                importDataExecutor
        );
    }

    @Bean("batchImportServiceV2")
    public ImportDataService batchImportServiceV2(
            @Qualifier("internalObjectQueryRepository") ObjectQueryRepository internalObjectQueryRepository,
            ImportErrorService importErrorService,
            ImportConfigService importConfigService,
            ImportDataProcessor importDataProcessor,
            ImportJobService importJobService
    ) {
        return new ImportDataService(
                importErrorService,
                internalObjectQueryRepository,
                importConfigService,
                importDataProcessor,
                importJobService
        );
    }
    //ProcessInsertUpdateBatch
    @Bean("processInsertUpdateBatch")
    public ImportDataProcessor processInsertUpdateBatch(
            ImportDataTransactionExecutor transactionExecutor,
            ImportErrorMessages importErrorMessages
    ) {
        return new ImportDataProcessor(
                transactionExecutor,
                importErrorMessages
        );
    }

    /** Messages for the user of import errors; a service adds its own reading with an ImportErrorMessageResolver bean. */
    @Bean("importErrorMessages")
    @ConditionalOnMissingBean(ImportErrorMessages.class)
    public ImportErrorMessages importErrorMessages(ObjectProvider<ImportErrorMessageResolver> resolvers) {
        return new ImportErrorMessages(resolvers.orderedStream().toList());
    }

    @Bean("importTransactionExecutor")
    public ImportDataTransactionExecutor importTransactionExecutor(
            ActionExecutor actionExecutor
    ) {
        return new ImportDataTransactionExecutor(
                actionExecutor
        );
    }

    @Bean
    @ConditionalOnMissingBean
    public GenericObjectInternalService genericObjectInternalService(
            GenericObjectConfigProperties genericObjectConfigProperties,
            @Qualifier("internalRequestClient") RequestClient requestClient
    ) {
        return new GenericObjectInternalService(genericObjectConfigProperties, requestClient);
    }


    @Bean("defaultSecurityFieldResolver")
    public SecurityFieldResolver defaultSecurityFieldResolver() {
        return new DefaultSecurityFieldResolver();
    }

    @Bean
    public SecurityFieldResolverFactory securityFieldResolverFactory(
            List<SecurityFieldResolver> securityFieldResolvers,
            @Qualifier("defaultSecurityFieldResolver") SecurityFieldResolver defaultSecurityFieldResolver) {
        return new SecurityFieldResolverFactory(securityFieldResolvers, defaultSecurityFieldResolver);
    }


    @Bean
    public PermissionService permissionService(
            DSLContext dslContext,
            SecurityCheckProvider securityCheckProvider,
            DataScopeResolver dataScopeResolver,
            SecurityFieldResolverFactory securityFieldResolverFactory) {
        return new PermissionService(dslContext, securityCheckProvider, dataScopeResolver, securityFieldResolverFactory);
    }

    @Bean
    public SecurityCheckProvider securityCheckProvider(
            DSLContext dslContext,
            DataScopeResolver dataScopeResolver) {
        return new SecurityCheckProvider(dslContext, dataScopeResolver);
    }

    @Bean("redisCacheOperatorService")
    @ConditionalOnMissingBean
    public RedisCacheOperator redisCacheOperator(
            @Qualifier("redisTemplateService") RedisTemplate<String, String> redisTemplate,
            StringRedisTemplate stringRedisTemplate) {
        return new RedisCacheOperatorService(redisTemplate, stringRedisTemplate);
    }

    @Bean("redisTemplateService")
    public RedisTemplate<String, String> redisTemplate(LettuceConnectionFactory factory) {
        RedisTemplate<String, String> template = new RedisTemplate<>();
        template.setConnectionFactory(factory);
        template.setKeySerializer(new StringRedisSerializer());
        template.setValueSerializer(new StringRedisSerializer());
        template.setHashKeySerializer(new StringRedisSerializer());
        template.setHashValueSerializer(new StringRedisSerializer());
        template.setEnableTransactionSupport(false);
        template.afterPropertiesSet();
        return template;
    }


    @Bean
    public GenericBaseExceptionResolver genericBaseExceptionResolver() {
        return new GenericBaseExceptionResolver();
    }

    @Bean
    public IntegrationLogWriter integrationLogWriter(IntegrationLogService integrationLogService) {
        return new IntegrationLogWriter(integrationLogService);
    }

    @Bean
    @ConditionalOnMissingBean
    public IntegrationLoggingAspect integrationLoggingAspect(
            IntegrationLogWriter integrationLogWriter,
            ObjectMapper objectMapper,
            Environment environment,
            List<IntegrationErrorResolver> errorResolvers) {

        return new IntegrationLoggingAspect(
                integrationLogWriter,
                objectMapper,
                environment,
                errorResolvers
        );
    }
}
