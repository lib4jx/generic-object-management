package com.msm.core.objects.config;

import com.msm.core.action.ActionDefinitionExecutor;
import com.msm.core.action.ActionHandlerFactory;
import com.msm.core.action.annotations.action.ConversionHandler;
import com.msm.core.action.annotations.hook.HookBefore;
import com.msm.core.action.condition.AlwaysTrueCondition;
import com.msm.core.action.context.ActionContext;
import com.msm.core.action.context.AnnotationUtility;
import com.msm.core.action.context.KeyDimensionResolver;
import com.msm.core.action.executor.DefaultActionExecutor;
import com.msm.core.action.hook.HookDefinitionExecutor;
import com.msm.core.action.hook.HookDefinitionHandlerFactory;
import com.msm.core.action.hook.HookEngine;
import com.msm.core.action.transaction.NoopTransactionHook;
import com.msm.core.action.transaction.TransactionHook;
import com.msm.core.action.transaction.TransactionUtils;
import com.msm.core.commons.Condition;
import com.msm.core.commons.Constants;
import com.msm.core.dynamicquery.context.ObjectMetadataContextHolder;
import com.msm.core.dynamicquery.ObjectMetadataFactory;
import com.msm.core.objects.config.provider.ObjectMetadataProvider;
import com.msm.core.objects.dto.ObjectConversionRequest;
import com.msm.core.validate.attr.ValueValidationHandler;
import com.msm.core.validate.attr.rules.AttributeSimpleRule;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * A handler declared with a composed annotation (such as {@code @ConversionHandler}) keeps the condition written on it.
 * On Spring 7 the merged {@code @Handler} no longer takes {@code condition} from the composed annotation by name, so
 * reading it from there registered every such handler as the default one.
 */
class HandlerConditionRegistrationTest {

    private static final String RESOURCE = "handlerconditiontestorder";
    private static final String FROM_INVOICE = "fromInvoice";
    private static final String FROM_COMPLAINT = "fromComplaint";
    private static final String FROM_ANY_SOURCE = "fromAnySource";
    private static final String INVOICE = "invoice";
    private static final String COMPLAINT = "complaintcase";
    private static final String QUOTATION = "quotation";

    private static AnnotationConfigApplicationContext context;

    @BeforeAll
    static void registerHandlers() {
        context = new AnnotationConfigApplicationContext();
        context.registerBean(ConversionHandlers.class);
        context.registerBean(ObjectBeanConfigInitializing.class, () -> new ObjectBeanConfigInitializing(
                context,
                context.getBeanProvider(ValueValidationHandler.class),
                context.getBeanProvider(AttributeSimpleRule.class),
                context.getBeanProvider(TransactionHook.class),
                context.getBeanProvider(ObjectMetadataProvider.class)));
        context.refresh();
    }

    @AfterAll
    static void restoreStaticState() {
        context.close();
        TransactionUtils.setHook(new NoopTransactionHook());
        ObjectMetadataContextHolder.setObjectMetadataContextProvider(ObjectMetadataFactory::getObjectMetadata);
    }

    @Test
    void composedHandlerIsRegisteredWithTheConditionWrittenOnIt() {
        List<ActionDefinitionExecutor> handlers = ActionHandlerFactory.getHandler(KeyDimensionResolver.resolveHandlerKey(conversionFrom(INVOICE)));

        assertThat(handlers)
                .extracting(handler -> handler.getCondition().getClass().getSimpleName())
                .containsExactlyInAnyOrder(FromInvoiceCondition.class.getSimpleName(),
                        FromComplaintCondition.class.getSimpleName(), AlwaysTrueCondition.class.getSimpleName());
    }

    @Test
    void conversionRunsTheHandlerWhoseConditionMatches() {
        assertThat(runConversion(INVOICE)).isEqualTo(FROM_INVOICE);
        assertThat(runConversion(COMPLAINT)).isEqualTo(FROM_COMPLAINT);
    }

    @Test
    void conversionNoConditionMatchesRunsTheHandlerWithoutCondition() {
        assertThat(runConversion(QUOTATION)).isEqualTo(FROM_ANY_SOURCE);
    }

    @Test
    void composedHookKeepsTheConditionWrittenOnIt() throws NoSuchMethodException {
        String hookKey = KeyDimensionResolver.resolveHookKey(
                AnnotationUtility.getAnnotationConfig(ConversionHandlers.class.getMethod("beforeConversionFromInvoice", ActionContext.class)));

        assertThat(HookDefinitionHandlerFactory.get(hookKey))
                .extracting(HookDefinitionExecutor::getCondition)
                .singleElement()
                .isInstanceOf(FromInvoiceCondition.class);
    }

    private String runConversion(String sourceObject) {
        DefaultActionExecutor executor = new DefaultActionExecutor(mock(HookEngine.class));
        return executor.execute(conversionFrom(sourceObject));
    }

    private static ActionContext<ObjectConversionRequest> conversionFrom(String sourceObject) {
        ObjectConversionRequest request = new ObjectConversionRequest();
        request.setSourceObject(sourceObject);
        request.setTargetObject(RESOURCE);
        return ActionContext.<ObjectConversionRequest>builder()
                .resource(RESOURCE)
                .action(Constants.OBJECT_CONVERSION_ACTION)
                .payload(request)
                .build();
    }

    public static class ConversionHandlers {

        @ConversionHandler(resource = RESOURCE, condition = FromInvoiceCondition.class)
        public String convertFromInvoice(ActionContext<ObjectConversionRequest> context) {
            return FROM_INVOICE;
        }

        @ConversionHandler(resource = RESOURCE, condition = FromComplaintCondition.class)
        public String convertFromComplaint(ActionContext<ObjectConversionRequest> context) {
            return FROM_COMPLAINT;
        }

        @ConversionHandler(resource = RESOURCE)
        public String convertFromAnySource(ActionContext<ObjectConversionRequest> context) {
            return FROM_ANY_SOURCE;
        }

        @HookBefore(resource = RESOURCE, action = Constants.OBJECT_CONVERSION_ACTION, condition = FromInvoiceCondition.class)
        public void beforeConversionFromInvoice(ActionContext<ObjectConversionRequest> context) {
            // registration only
        }
    }

    public static class FromInvoiceCondition implements Condition<ActionContext<ObjectConversionRequest>> {
        @Override
        public boolean matches(ActionContext<ObjectConversionRequest> context) {
            return INVOICE.equals(context.getPayload().getSourceObject());
        }
    }

    public static class FromComplaintCondition implements Condition<ActionContext<ObjectConversionRequest>> {
        @Override
        public boolean matches(ActionContext<ObjectConversionRequest> context) {
            return COMPLAINT.equals(context.getPayload().getSourceObject());
        }
    }
}
