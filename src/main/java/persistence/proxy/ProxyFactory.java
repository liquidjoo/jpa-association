package persistence.proxy;

import net.bytebuddy.ByteBuddy;
import net.bytebuddy.dynamic.DynamicType;
import net.bytebuddy.implementation.MethodDelegation;
import net.bytebuddy.matcher.ElementMatchers;
import persistence.loader.SimpleEntityLoader;

import java.lang.reflect.Constructor;


public class ProxyFactory {


    public static <T> T createProxy(Class<T> entityType, Long id, SimpleEntityLoader loader) {
        return createProxy(entityType, id, loader, null);
    }

    public static <T> T createProxy(Class<T> entityType, Long id, SimpleEntityLoader loader,
                                    persistence.context.SimplePersistenceContext persistenceContext) {
        try {
            LazyLoadingInterceptor interceptor = new LazyLoadingInterceptor(entityType, id, loader, persistenceContext);

            DynamicType.Unloaded<T> dynamicType = new ByteBuddy()
                    .subclass(entityType)  // Entity 클래스 상속
                    .implement(LazyLoadingProxy.class)  // LazyLoadingProxy 구현
                    .method(ElementMatchers.any())  // 모든 메서드 가로채기
                    .intercept(MethodDelegation.to(interceptor))  // Interceptor에 위임
                    .make();

            Class<? extends T> proxyClass = dynamicType
                    .load(entityType.getClassLoader())
                    .getLoaded();

            Constructor<? extends T> constructor = proxyClass.getDeclaredConstructor();
            constructor.setAccessible(true);
            T proxy = constructor.newInstance();

            java.lang.reflect.Field idField = entityType.getDeclaredField("id");
            idField.setAccessible(true);
            idField.set(proxy, id);

            return proxy;

        } catch (Exception e) {
            throw new RuntimeException("Failed to create proxy for " + entityType.getSimpleName(), e);
        }
    }

    public static boolean isProxy(Object entity) {
        return entity instanceof LazyLoadingProxy;
    }

    public static void initializeProxy(Object entity) {
        if (entity instanceof LazyLoadingProxy) {
            ((LazyLoadingProxy) entity).initialize();
        }
    }

    public static boolean isInitialized(Object entity) {
        if (entity instanceof LazyLoadingProxy) {
            return ((LazyLoadingProxy) entity).isInitialized();
        }
        return true;
    }
}
