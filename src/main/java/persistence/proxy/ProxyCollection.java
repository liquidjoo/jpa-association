package persistence.proxy;

import persistence.context.CollectionKey;
import persistence.loader.CollectionLoader;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;


public class ProxyCollection<E> extends ArrayList<E> implements LazyLoadingProxy {
    private final CollectionKey collectionKey;
    private final CollectionLoader loader;
    private boolean initialized = false;
    private List<E> originalSnapshot;  // 초기 로드 시점의 데이터 (orphanRemoval 용)

    public ProxyCollection(CollectionKey collectionKey, CollectionLoader loader) {
        this.collectionKey = collectionKey;
        this.loader = loader;
    }

    public List<E> getOriginalSnapshot() {
        if (originalSnapshot == null) {
            return Collections.emptyList();
        }
        return new ArrayList<>(originalSnapshot);
    }

    @Override
    public boolean isInitialized() {
        return initialized;
    }

    @Override
    public void initialize() {
        if (!initialized) {
            try {
                List<E> loadedCollection = (List<E>) loader.loadCollection(collectionKey);

                super.clear();
                super.addAll(loadedCollection);

                originalSnapshot = new ArrayList<>(loadedCollection);

                initialized = true;
            } catch (Exception e) {
                throw new RuntimeException("Failed to initialize collection: " + collectionKey, e);
            }
        }
    }

    @Override
    public Object getTarget() {
        return initialized ? this : null;
    }

    @Override
    public int size() {
        initialize();
        return super.size();
    }

    @Override
    public boolean isEmpty() {
        initialize();
        return super.isEmpty();
    }

    @Override
    public boolean contains(Object o) {
        initialize();
        return super.contains(o);
    }

    @Override
    public Iterator<E> iterator() {
        initialize();
        return super.iterator();
    }

    @Override
    public Object[] toArray() {
        initialize();
        return super.toArray();
    }

    @Override
    public <T> T[] toArray(T[] a) {
        initialize();
        return super.toArray(a);
    }

    @Override
    public boolean add(E e) {
        initialize();
        return super.add(e);
    }

    @Override
    public boolean remove(Object o) {
        initialize();
        return super.remove(o);
    }

    @Override
    public boolean containsAll(Collection<?> c) {
        initialize();
        return super.containsAll(c);
    }

    @Override
    public boolean addAll(Collection<? extends E> c) {
        initialize();
        return super.addAll(c);
    }

    @Override
    public boolean addAll(int index, Collection<? extends E> c) {
        initialize();
        return super.addAll(index, c);
    }

    @Override
    public boolean removeAll(Collection<?> c) {
        initialize();
        return super.removeAll(c);
    }

    @Override
    public boolean retainAll(Collection<?> c) {
        initialize();
        return super.retainAll(c);
    }

    @Override
    public void clear() {
        initialize();
        super.clear();
    }

    @Override
    public E get(int index) {
        initialize();
        return super.get(index);
    }

    @Override
    public E set(int index, E element) {
        initialize();
        return super.set(index, element);
    }

    @Override
    public void add(int index, E element) {
        initialize();
        super.add(index, element);
    }

    @Override
    public E remove(int index) {
        initialize();
        return super.remove(index);
    }

    @Override
    public int indexOf(Object o) {
        initialize();
        return super.indexOf(o);
    }

    @Override
    public int lastIndexOf(Object o) {
        initialize();
        return super.lastIndexOf(o);
    }

    @Override
    public ListIterator<E> listIterator() {
        initialize();
        return super.listIterator();
    }

    @Override
    public ListIterator<E> listIterator(int index) {
        initialize();
        return super.listIterator(index);
    }

    @Override
    public List<E> subList(int fromIndex, int toIndex) {
        initialize();
        return super.subList(fromIndex, toIndex);
    }

    @Override
    public void forEach(Consumer<? super E> action) {
        initialize();
        super.forEach(action);
    }

    @Override
    public boolean removeIf(Predicate<? super E> filter) {
        initialize();
        return super.removeIf(filter);
    }

    @Override
    public void replaceAll(UnaryOperator<E> operator) {
        initialize();
        super.replaceAll(operator);
    }

    @Override
    public void sort(Comparator<? super E> c) {
        initialize();
        super.sort(c);
    }

    @Override
    public Spliterator<E> spliterator() {
        initialize();
        return super.spliterator();
    }

    @Override
    public Stream<E> stream() {
        initialize();
        return super.stream();
    }

    @Override
    public Stream<E> parallelStream() {
        initialize();
        return super.parallelStream();
    }

    @Override
    public String toString() {
        if (!initialized) {
            return "ProxyCollection[" + collectionKey + ", initialized=false]";
        }
        return super.toString();
    }
}
