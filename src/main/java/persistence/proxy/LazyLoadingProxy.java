package persistence.proxy;


public interface LazyLoadingProxy {

    boolean isInitialized();

    void initialize();

    Object getTarget();
}
