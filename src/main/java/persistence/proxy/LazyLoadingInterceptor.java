package persistence.proxy;

import net.bytebuddy.implementation.bind.annotation.AllArguments;
import net.bytebuddy.implementation.bind.annotation.Origin;
import net.bytebuddy.implementation.bind.annotation.RuntimeType;
import net.bytebuddy.implementation.bind.annotation.SuperCall;
import persistence.loader.SimpleEntityLoader;

import java.lang.reflect.Method;
import java.util.concurrent.Callable;


public class LazyLoadingInterceptor implements LazyLoadingProxy {
    private final Class<?> entityType;
    private final Long id;
    private final SimpleEntityLoader loader;
    private final persistence.context.SimplePersistenceContext persistenceContext;
    // 실제 Entity
    private Object target;
    private boolean initialized = false;

    public LazyLoadingInterceptor(Class<?> entityType, Long id, SimpleEntityLoader loader,
                                  persistence.context.SimplePersistenceContext persistenceContext) {
        this.entityType = entityType;
        this.id = id;
        this.loader = loader;
        this.persistenceContext = persistenceContext;
    }

    @RuntimeType
    public Object intercept(@Origin Method method,
                            @SuperCall Callable<?> zuper,
                            @AllArguments Object[] args) throws Exception {
        String methodName = method.getName();

        if (methodName.equals("isInitialized")) {
            return isInitialized();
        }
        if (methodName.equals("initialize")) {
            initialize();
            return null;
        }
        if (methodName.equals("getTarget")) {
            return getTarget();
        }

        if (methodName.equals("getId")) {
            return id;
        }

        if (methodName.equals("setId")) {
            return null;
        }

        if (methodName.equals("toString")) {
            if (!initialized) {
                return entityType.getSimpleName() + "$Proxy[id=" + id + ", initialized=false]";
            }
            return target.toString();
        }

        if (methodName.equals("equals")) {
            if (args.length == 1) {
                Object other = args[0];
                if (other instanceof LazyLoadingProxy otherProxy) {
                    return id.equals(((LazyLoadingInterceptor) otherProxy).id);
                }
                if (!initialized) {
                    initialize();
                }
                return target.equals(other);
            }
        }

        if (methodName.equals("hashCode")) {
            return id.hashCode();
        }

        if (!initialized) {
            initialize();
        }

        return method.invoke(target, args);
    }

    @Override
    public boolean isInitialized() {
        return initialized;
    }

    @Override
    public void initialize() {
        if (!initialized) {
            try {
                if (persistenceContext != null) {
                    persistence.context.EntityKey key = new persistence.context.EntityKey(entityType, id);
                    Object cached = persistenceContext.getEntityFromCache(key);

                    if (cached != null && !(cached instanceof LazyLoadingProxy)) {
                        target = cached;
                        initialized = true;
                        return;
                    }

                    target = loader.load(entityType, id);

                    if (target != null) {
                        persistenceContext.putEntityInCache(key, target);
                    }
                } else {
                    target = loader.load(entityType, id);
                }
                initialized = true;
            } catch (Exception e) {
                throw new RuntimeException("Failed to initialize proxy for " + entityType.getSimpleName() + "#" + id, e);
            }
        }
    }

    @Override
    public Object getTarget() {
        return target;
    }

    public Long getId() {
        return id;
    }
}
