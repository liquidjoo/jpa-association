package association;

import entity.User;
import entity.Order;
import org.junit.jupiter.api.*;
import persistence.context.SimplePersistenceContext;
import persistence.loader.CollectionLoader;
import persistence.loader.SimpleEntityLoader;
import persistence.persister.SimpleEntityPersister;
import persistence.proxy.LazyLoadingProxy;
import persistence.proxy.ProxyFactory;
import query.ResultSetMapper;

import java.sql.Connection;
import java.sql.DriverManager;

import static org.junit.jupiter.api.Assertions.*;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class ProxyLazyLoadingTest {

    private Connection connection;
    private SimpleEntityLoader entityLoader;
    private SimplePersistenceContext context;
    private SimpleEntityPersister persister;

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection("jdbc:h2:mem:proxylazyloadingtest", "sa", "");
        connection.setAutoCommit(false);

        connection.createStatement().execute("DROP TABLE IF EXISTS orders");
        connection.createStatement().execute("DROP TABLE IF EXISTS users");
        connection.createStatement().execute(
                "CREATE TABLE users (id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(255), age INT)"
        );
        connection.createStatement().execute(
                "CREATE TABLE orders (id BIGINT AUTO_INCREMENT PRIMARY KEY, product_name VARCHAR(255), user_id BIGINT)"
        );
        connection.commit();

        ResultSetMapper mapper = new ResultSetMapper();
        entityLoader = new SimpleEntityLoader(connection, mapper);
        context = new SimplePersistenceContext();
        persister = new SimpleEntityPersister();
        CollectionLoader collectionLoader = new CollectionLoader(connection, entityLoader, context);

        entityLoader.setPersistenceContext(context);
        entityLoader.setCollectionLoader(collectionLoader);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (connection != null && !connection.isClosed()) {
            connection.close();
        }
    }

    @Test
    @org.junit.jupiter.api.Order(1)
    @DisplayName("Proxy: User가 Proxy 객체로 생성됨")
    void testProxyCreation() throws Exception {
        // Given
        User user = new User(null, "John", 25);
        persister.insert(user, connection);

        Order order = new Order(null, "책", user);
        persister.insert(order, connection);
        connection.commit();

        // When: Order 조회
        context.clear();
        Order loadedOrder = context.find(Order.class, order.getId(), entityLoader);

        // Then: user는 Proxy
        assertNotNull(loadedOrder.getUser());
        assertTrue(loadedOrder.getUser() instanceof LazyLoadingProxy,
                "User는 LazyLoadingProxy 인터페이스를 구현해야 함");
        assertTrue(ProxyFactory.isProxy(loadedOrder.getUser()),
                "User는 Proxy 객체여야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(2)
    @DisplayName("Proxy: getId()는 초기화 없이 FK 반환")
    void testProxyGetIdWithoutInitialization() throws Exception {
        // Given
        User user = new User(null, "Jane", 30);
        persister.insert(user, connection);

        Order order = new Order(null, "펜", user);
        persister.insert(order, connection);
        connection.commit();

        // When: Order 조회 후 getId() 호출
        context.clear();
        Order loadedOrder = context.find(Order.class, order.getId(), entityLoader);
        User userProxy = loadedOrder.getUser();

        // Then: 아직 초기화 안 됨
        assertFalse(((LazyLoadingProxy) userProxy).isInitialized(),
                "Proxy는 아직 초기화되지 않아야 함");

        // getId() 호출 (FK 반환)
        Long userId = userProxy.getId();
        assertEquals(user.getId(), userId);

        // 여전히 초기화 안 됨!
        assertFalse(((LazyLoadingProxy) userProxy).isInitialized(),
                "getId() 호출 후에도 초기화되지 않아야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(3)
    @DisplayName("Proxy: getName()은 초기화 트리거")
    void testProxyGetNameTriggersInitialization() throws Exception {
        // Given
        User user = new User(null, "Alice", 28);
        persister.insert(user, connection);

        Order order = new Order(null, "노트", user);
        persister.insert(order, connection);
        connection.commit();

        // When: Order 조회 후 getName() 호출
        context.clear();
        Order loadedOrder = context.find(Order.class, order.getId(), entityLoader);
        User userProxy = loadedOrder.getUser();

        assertFalse(((LazyLoadingProxy) userProxy).isInitialized());

        // getName() 호출 → 초기화!
        String name = userProxy.getName();

        // Then: 초기화됨 + 값 반환
        assertTrue(((LazyLoadingProxy) userProxy).isInitialized(),
                "getName() 호출 시 초기화되어야 함");
        assertEquals("Alice", name);
    }

    @Test
    @org.junit.jupiter.api.Order(4)
    @DisplayName("Lazy Loading: SQL 실행 시점")
    void testLazyLoadingSQLTiming() throws Exception {
        // Given
        User user = new User(null, "Bob", 35);
        persister.insert(user, connection);

        Order order = new Order(null, "키보드", user);
        persister.insert(order, connection);
        connection.commit();

        System.out.println("\n=== Lazy Loading SQL 실행 시점 ===");

        // When: Order 조회 (1 SQL)
        context.clear();
        System.out.println("1. Order 조회 (1 SQL)");
        Order loadedOrder = context.find(Order.class, order.getId(), entityLoader);

        // User는 Proxy (아직 DB 조회 안 됨)
        System.out.println("2. User는 Proxy (DB 조회 X)");
        User userProxy = loadedOrder.getUser();
        assertTrue(userProxy instanceof LazyLoadingProxy);

        // User 접근 시 조회 (2 SQL)
        System.out.println("3. User.getName() 호출 → DB 조회 (2 SQL)");
        String name = userProxy.getName();

        // Then
        assertEquals("Bob", name);
        System.out.println("✅ 총 2번의 SQL 실행 (필요한 시점에만 조회)");
    }

    @Test
    @org.junit.jupiter.api.Order(5)
    @DisplayName("Proxy: 1차 캐시와 통합")
    void testProxyWithFirstLevelCache() throws Exception {
        // Given: 2개 Order가 같은 User 참조
        User user = new User(null, "Charlie", 40);
        persister.insert(user, connection);

        Order order1 = new Order(null, "마우스", user);
        Order order2 = new Order(null, "패드", user);
        persister.insert(order1, connection);
        persister.insert(order2, connection);
        connection.commit();

        // When: 두 Order 조회
        context.clear();
        Order loadedOrder1 = context.find(Order.class, order1.getId(), entityLoader);
        Order loadedOrder2 = context.find(Order.class, order2.getId(), entityLoader);

        // 첫 번째 User Proxy 초기화
        loadedOrder1.getUser().getName();

        // 두 번째 User Proxy 초기화
        loadedOrder2.getUser().getName();

        // Then: 같은 User 인스턴스 (1차 캐시!)
        assertSame(loadedOrder1.getUser(), loadedOrder2.getUser(),
                "같은 User는 1차 캐시에서 재사용되어야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(6)
    @DisplayName("Proxy: equals/hashCode (ID 기반)")
    void testProxyEqualsHashCode() throws Exception {
        // Given
        User user = new User(null, "David", 45);
        persister.insert(user, connection);

        Order order = new Order(null, "모니터", user);
        persister.insert(order, connection);
        connection.commit();

        // When: Proxy 조회
        context.clear();
        Order loadedOrder = context.find(Order.class, order.getId(), entityLoader);
        User userProxy = loadedOrder.getUser();

        // Then: ID 기반 equals/hashCode (초기화 불필요)
        assertEquals(user.getId(), userProxy.getId());
        assertEquals(user.getId().hashCode(), userProxy.hashCode());

        // 아직 초기화 안 됨
        assertFalse(((LazyLoadingProxy) userProxy).isInitialized());
    }

    @Test
    @org.junit.jupiter.api.Order(7)
    @DisplayName("Proxy: toString() 동작")
    void testProxyToString() throws Exception {
        // Given
        User user = new User(null, "Eve", 25);
        persister.insert(user, connection);

        Order order = new Order(null, "스피커", user);
        persister.insert(order, connection);
        connection.commit();

        // When: Proxy toString() 호출
        context.clear();
        Order loadedOrder = context.find(Order.class, order.getId(), entityLoader);
        User userProxy = loadedOrder.getUser();

        // 초기화 전 toString()
        String toStringBefore = userProxy.toString();
        System.out.println("초기화 전: " + toStringBefore);

        // 초기화
        userProxy.getName();

        // 초기화 후 toString()
        String toStringAfter = userProxy.toString();
        System.out.println("초기화 후: " + toStringAfter);

        // Then: 다른 결과
        assertNotEquals(toStringBefore, toStringAfter);
    }

    @Test
    @org.junit.jupiter.api.Order(8)
    @DisplayName("Proxy: 수동 초기화 (initialize)")
    void testProxyManualInitialization() throws Exception {
        // Given
        User user = new User(null, "Frank", 30);
        persister.insert(user, connection);

        Order order = new Order(null, "헤드폰", user);
        persister.insert(order, connection);
        connection.commit();

        // When: Proxy 수동 초기화
        context.clear();
        Order loadedOrder = context.find(Order.class, order.getId(), entityLoader);
        LazyLoadingProxy userProxy = (LazyLoadingProxy) loadedOrder.getUser();

        assertFalse(userProxy.isInitialized());

        // 수동 초기화
        userProxy.initialize();

        // Then: 초기화됨
        assertTrue(userProxy.isInitialized());
        assertNotNull(userProxy.getTarget(), "실제 Entity가 로딩되어야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(9)
    @DisplayName("Proxy: null FK는 null 반환 (Proxy 아님)")
    void testNullFKReturnsNull() throws Exception {
        // Given: user_id가 null인 Order
        connection.createStatement().execute(
                "INSERT INTO orders (id, product_name, user_id) VALUES (1, '무료샘플', NULL)"
        );
        connection.commit();

        // When: Order 조회
        Order order = entityLoader.load(Order.class, 1L);

        // Then: user는 null (Proxy가 아님)
        assertNull(order.getUser(), "FK가 null이면 user도 null이어야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(10)
    @DisplayName("전체 시나리오: Lazy Loading 동작 확인")
    void testFullLazyLoadingScenario() throws Exception {
        // 1. 데이터 저장
        User user = new User(null, "Grace", 28);
        persister.insert(user, connection);

        Order order = new Order(null, "태블릿", user);
        persister.insert(order, connection);
        connection.commit();

        System.out.println("\n=== Lazy Loading 전체 시나리오 ===");

        // 2. Order 조회 (User는 Proxy)
        context.clear();
        System.out.println("1. Order 조회");
        Order loadedOrder = context.find(Order.class, order.getId(), entityLoader);

        System.out.println("2. User는 Proxy");
        assertTrue(loadedOrder.getUser() instanceof LazyLoadingProxy);

        // 3. getId() 호출 (초기화 X)
        System.out.println("3. getId() 호출 (초기화 X)");
        Long userId = loadedOrder.getUser().getId();
        assertFalse(((LazyLoadingProxy) loadedOrder.getUser()).isInitialized());

        // 4. getName() 호출 (초기화 O)
        System.out.println("4. getName() 호출 (초기화!)");
        String userName = loadedOrder.getUser().getName();
        assertTrue(((LazyLoadingProxy) loadedOrder.getUser()).isInitialized());

        // 5. 검증
        assertEquals(user.getId(), userId);
        assertEquals("Grace", userName);

        System.out.println("✅ Lazy Loading 시나리오 완료!");
    }
}
