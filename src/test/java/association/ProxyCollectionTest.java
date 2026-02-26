package association;



import entity.User;
import entity.Order;
import org.junit.jupiter.api.*;
import persistence.context.SimplePersistenceContext;
import persistence.loader.CollectionLoader;
import persistence.loader.SimpleEntityLoader;
import persistence.persister.SimpleEntityPersister;
import persistence.proxy.ProxyCollection;
import query.ResultSetMapper;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class ProxyCollectionTest {
    private Connection connection;
    private SimpleEntityLoader entityLoader;
    private SimplePersistenceContext context;
    private SimpleEntityPersister persister;
    private CollectionLoader collectionLoader;

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection("jdbc:h2:mem:step4test", "sa", "");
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
        collectionLoader = new CollectionLoader(connection, entityLoader, context);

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
    @DisplayName("ProxyCollection: 생성 확인")
    void testProxyCollectionCreation() throws Exception {
        // Given
        User user = new User(null, "John", 25);
        persister.insert(user, connection);

        Order order = new Order(null, "책", user);
        persister.insert(order, connection);
        connection.commit();

        // When: User 조회
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        List<Order> orders = loadedUser.getOrders();

        // Then: ProxyCollection
        assertTrue(orders instanceof ProxyCollection,
                "Orders는 ProxyCollection이어야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(2)
    @DisplayName("ProxyCollection: 초기 상태는 미초기화")
    void testProxyCollectionInitialState() throws Exception {
        // Given
        User user = new User(null, "Jane", 30);
        persister.insert(user, connection);

        Order order = new Order(null, "펜", user);
        persister.insert(order, connection);
        connection.commit();

        // When: User 조회 (Orders 접근 전)
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        List<Order> orders = loadedUser.getOrders();

        // Then: 아직 미초기화
        ProxyCollection<?> proxyCollection = (ProxyCollection<?>) orders;
        assertFalse(proxyCollection.isInitialized(),
                "ProxyCollection은 아직 초기화되지 않아야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(3)
    @DisplayName("ProxyCollection: size() 호출 시 초기화")
    void testProxyCollectionSizeInitializes() throws Exception {
        // Given
        User user = new User(null, "Alice", 28);
        persister.insert(user, connection);

        Order order1 = new Order(null, "키보드", user);
        Order order2 = new Order(null, "마우스", user);
        persister.insert(order1, connection);
        persister.insert(order2, connection);
        connection.commit();

        // When: size() 호출
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        List<Order> orders = loadedUser.getOrders();

        ProxyCollection<?> proxyCollection = (ProxyCollection<?>) orders;
        assertFalse(proxyCollection.isInitialized());

        // size() 호출 → 초기화!
        int size = orders.size();

        // Then: 초기화됨
        assertTrue(proxyCollection.isInitialized(), "size() 호출 시 초기화되어야 함");
        assertEquals(2, size);
    }

    @Test
    @org.junit.jupiter.api.Order(4)
    @DisplayName("ProxyCollection: get() 호출 시 초기화")
    void testProxyCollectionGetInitializes() throws Exception {
        // Given
        User user = new User(null, "Bob", 35);
        persister.insert(user, connection);

        Order order = new Order(null, "모니터", user);
        persister.insert(order, connection);
        connection.commit();

        // When: get(0) 호출
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        List<Order> orders = loadedUser.getOrders();

        ProxyCollection<?> proxyCollection = (ProxyCollection<?>) orders;
        assertFalse(proxyCollection.isInitialized());

        // get() 호출 → 초기화!
        Order firstOrder = orders.get(0);

        // Then: 초기화됨
        assertTrue(proxyCollection.isInitialized(), "get() 호출 시 초기화되어야 함");
        assertNotNull(firstOrder);
        assertEquals("모니터", firstOrder.getProductName());
    }

    @Test
    @org.junit.jupiter.api.Order(5)
    @DisplayName("ProxyCollection: isEmpty() 호출 시 초기화")
    void testProxyCollectionIsEmptyInitializes() throws Exception {
        // Given
        User user = new User(null, "Charlie", 40);
        persister.insert(user, connection);

        Order order = new Order(null, "스피커", user);
        persister.insert(order, connection);
        connection.commit();

        // When: isEmpty() 호출
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        List<Order> orders = loadedUser.getOrders();

        ProxyCollection<?> proxyCollection = (ProxyCollection<?>) orders;
        assertFalse(proxyCollection.isInitialized());

        // isEmpty() 호출 → 초기화!
        boolean empty = orders.isEmpty();

        // Then: 초기화됨
        assertTrue(proxyCollection.isInitialized(), "isEmpty() 호출 시 초기화되어야 함");
        assertFalse(empty);
    }

    @Test
    @org.junit.jupiter.api.Order(6)
    @DisplayName("ProxyCollection: add() 호출 시 초기화")
    void testProxyCollectionAddInitializes() throws Exception {
        // Given
        User user = new User(null, "David", 45);
        persister.insert(user, connection);

        Order order1 = new Order(null, "헤드폰", user);
        persister.insert(order1, connection);
        connection.commit();

        // When: add() 호출
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        List<Order> orders = loadedUser.getOrders();

        ProxyCollection<?> proxyCollection = (ProxyCollection<?>) orders;
        assertFalse(proxyCollection.isInitialized());

        // add() 호출 → 초기화!
        Order newOrder = new Order(null, "마이크");
        newOrder.setUser(loadedUser);
        orders.add(newOrder);

        // Then: 초기화됨 + 추가됨
        assertTrue(proxyCollection.isInitialized(), "add() 호출 시 초기화되어야 함");
        assertEquals(2, orders.size());
    }

    @Test
    @org.junit.jupiter.api.Order(7)
    @DisplayName("ProxyCollection: iterator() 호출 시 초기화")
    void testProxyCollectionIteratorInitializes() throws Exception {
        // Given
        User user = new User(null, "Eve", 25);
        persister.insert(user, connection);

        Order order1 = new Order(null, "책", user);
        Order order2 = new Order(null, "펜", user);
        persister.insert(order1, connection);
        persister.insert(order2, connection);
        connection.commit();

        // When: iterator() 사용 (for-each)
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        List<Order> orders = loadedUser.getOrders();

        ProxyCollection<?> proxyCollection = (ProxyCollection<?>) orders;
        assertFalse(proxyCollection.isInitialized());

        // for-each → iterator() → 초기화!
        int count = 0;
        for (Order order : orders) {
            count++;
        }

        // Then: 초기화됨
        assertTrue(proxyCollection.isInitialized(), "iterator() 호출 시 초기화되어야 함");
        assertEquals(2, count);
    }

    @Test
    @org.junit.jupiter.api.Order(8)
    @DisplayName("ProxyCollection: toString() 미초기화 상태")
    void testProxyCollectionToStringBeforeInit() throws Exception {
        // Given
        User user = new User(null, "Frank", 30);
        persister.insert(user, connection);

        Order order = new Order(null, "태블릿", user);
        persister.insert(order, connection);
        connection.commit();

        // When: toString() 호출 (초기화 전)
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        List<Order> orders = loadedUser.getOrders();

        ProxyCollection<?> proxyCollection = (ProxyCollection<?>) orders;

        // toString() (초기화 전)
        String toStringBefore = orders.toString();
        System.out.println("초기화 전: " + toStringBefore);

        assertTrue(toStringBefore.contains("initialized=false"),
                "초기화 전 toString()은 초기화 상태를 표시해야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(9)
    @DisplayName("ProxyCollection: 빈 컬렉션 초기화")
    void testProxyCollectionEmptyInitialization() throws Exception {
        // Given: Order 없는 User
        User user = new User(null, "Grace", 28);
        persister.insert(user, connection);
        connection.commit();

        // When: Orders 접근
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        List<Order> orders = loadedUser.getOrders();

        ProxyCollection<?> proxyCollection = (ProxyCollection<?>) orders;
        assertFalse(proxyCollection.isInitialized());

        // size() 호출 → 초기화!
        int size = orders.size();

        // Then: 초기화됨 (빈 컬렉션)
        assertTrue(proxyCollection.isInitialized());
        assertEquals(0, size);
        assertTrue(orders.isEmpty());
    }

    @Test
    @org.junit.jupiter.api.Order(10)
    @DisplayName("전체 시나리오: ProxyCollection Lazy Loading")
    void testFullProxyCollectionScenario() throws Exception {
        // 1. 데이터 저장
        User user = new User(null, "Henry", 50);
        persister.insert(user, connection);

        Order order1 = new Order(null, "프린터", user);
        Order order2 = new Order(null, "스캐너", user);
        Order order3 = new Order(null, "복사기", user);
        persister.insert(order1, connection);
        persister.insert(order2, connection);
        persister.insert(order3, connection);
        connection.commit();

        System.out.println("\n=== ProxyCollection Lazy Loading 시나리오 ===");

        // 2. User 조회 (Orders는 ProxyCollection)
        context.clear();
        System.out.println("1. User 조회 (Orders는 ProxyCollection, 미초기화)");
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        List<Order> orders = loadedUser.getOrders();

        assertTrue(orders instanceof ProxyCollection);
        assertFalse(((ProxyCollection<?>) orders).isInitialized());

        // 3. size() 호출 → 초기화!
        System.out.println("2. size() 호출 → DB 조회 (초기화!)");
        int size = orders.size();

        assertTrue(((ProxyCollection<?>) orders).isInitialized());
        assertEquals(3, size);

        // 4. 이후 접근은 초기화 불필요
        System.out.println("3. get(0) 호출 → DB 조회 X (이미 초기화됨)");
        Order firstOrder = orders.get(0);
        assertNotNull(firstOrder);

        System.out.println("✅ ProxyCollection Lazy Loading 완료!");
        System.out.println("   - 총 DB 조회: 2번 (User 1번 + Orders 1번)");
    }
}
