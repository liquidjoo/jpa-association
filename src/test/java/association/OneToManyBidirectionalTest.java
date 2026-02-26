package association;

import entity.User;
import entity.Order;
import org.junit.jupiter.api.*;
import persistence.context.SimplePersistenceContext;
import persistence.loader.CollectionLoader;
import persistence.loader.SimpleEntityLoader;
import persistence.persister.SimpleEntityPersister;
import query.ResultSetMapper;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class OneToManyBidirectionalTest {

    private Connection connection;
    private SimpleEntityLoader entityLoader;
    private SimplePersistenceContext context;
    private SimpleEntityPersister persister;
    private CollectionLoader collectionLoader;

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection("jdbc:h2:mem:onetomanybitest", "sa", "");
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
    @DisplayName("@OneToMany: User → Orders 조회")
    void testOneToManyLoad() throws Exception {
        // Given: User + 2 Orders
        User user = new User(null, "John", 25);
        persister.insert(user, connection);

        Order order1 = new Order(null, "책", user);
        Order order2 = new Order(null, "펜", user);
        persister.insert(order1, connection);
        persister.insert(order2, connection);
        connection.commit();

        // When: User 조회 후 Orders 접근
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        List<Order> orders = loadedUser.getOrders();

        // Then: 2개 Order 조회됨
        assertNotNull(orders);
        assertEquals(2, orders.size());
    }

    @Test
    @org.junit.jupiter.api.Order(2)
    @DisplayName("CollectionLoader: FK 기반 조회")
    void testCollectionLoaderFKBased() throws Exception {
        // Given
        User user = new User(null, "Jane", 30);
        persister.insert(user, connection);

        Order order1 = new Order(null, "키보드", user);
        Order order2 = new Order(null, "마우스", user);
        Order order3 = new Order(null, "모니터", user);
        persister.insert(order1, connection);
        persister.insert(order2, connection);
        persister.insert(order3, connection);
        connection.commit();

        // When: User의 Orders 조회
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        List<Order> orders = loadedUser.getOrders();

        // Then: FK(user_id) 기반으로 조회됨
        assertEquals(3, orders.size());
        orders.forEach(order -> {
            assertEquals(user.getId(), order.getUser().getId(),
                    "모든 Order의 user_id가 동일해야 함");
        });
    }

    @Test
    @org.junit.jupiter.api.Order(3)
    @DisplayName("CollectionLoader: EntityLoader 재사용 (1차 캐시)")
    void testCollectionLoaderReusesEntityLoader() throws Exception {
        // Given
        User user = new User(null, "Alice", 28);
        persister.insert(user, connection);

        Order order = new Order(null, "노트", user);
        persister.insert(order, connection);
        connection.commit();

        // When: Order를 먼저 조회 (1차 캐시에 저장)
        context.clear();
        Order cachedOrder = context.find(Order.class, order.getId(), entityLoader);

        // User 조회 후 Orders 접근
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        List<Order> orders = loadedUser.getOrders();

        // Then: 1차 캐시의 Order 재사용
        assertEquals(1, orders.size());
        assertSame(cachedOrder, orders.get(0),
                "CollectionLoader는 1차 캐시의 Order를 재사용해야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(4)
    @DisplayName("Collection Cache: 중복 조회 방지")
    void testCollectionCache() throws Exception {
        // Given
        User user = new User(null, "Bob", 35);
        persister.insert(user, connection);

        Order order = new Order(null, "스피커", user);
        persister.insert(order, connection);
        connection.commit();

        // When: Orders 2번 접근
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);

        List<Order> orders1 = loadedUser.getOrders();  // DB 조회
        List<Order> orders2 = loadedUser.getOrders();  // Collection Cache

        // Then: 같은 List 인스턴스
        assertSame(orders1, orders2, "Collection Cache에서 재사용해야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(5)
    @DisplayName("편의 메서드: 양방향 동기화")
    void testConvenienceMethod() throws Exception {
        // Given
        User user = new User(null, "Charlie", 40);
        Order order = new Order(null, "헤드폰");

        // When: 편의 메서드 사용
        user.addOrder(order);

        // Then: 양방향 설정 확인
        assertTrue(user.getOrders().contains(order), "User의 orders에 추가되어야 함");
        assertSame(user, order.getUser(), "Order의 user가 설정되어야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(6)
    @DisplayName("양방향 동기화 실패: 한쪽만 설정")
    void testBidirectionalSyncFailure() throws Exception {
        // Given
        User user = new User(null, "David", 45);
        persister.insert(user, connection);

        Order order = new Order(null, "태블릿");
        order.setUser(user);  // Order → User만 설정
        // user.addOrder(order) 호출 안 함!

        persister.insert(order, connection);
        connection.commit();

        // When: User 조회
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        List<Order> orders = loadedUser.getOrders();

        // Then: DB에 FK 있으므로 조회됨 (하지만 저장 전 메모리에서는 불일치)
        assertEquals(1, orders.size());

        System.out.println("⚠️ 주의: 양방향 설정을 한쪽만 하면 메모리와 DB 불일치 발생");
        System.out.println("✅ 해결: 편의 메서드(addOrder) 사용 필수!");
    }

    @Test
    @org.junit.jupiter.api.Order(7)
    @DisplayName("순환 참조: User ↔ Order")
    void testCircularReference() throws Exception {
        // Given
        User user = new User(null, "Eve", 25);
        persister.insert(user, connection);

        Order order = new Order(null, "프린터", user);
        persister.insert(order, connection);
        connection.commit();

        // When: User → Order → User 순환 탐색
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);

        List<Order> orders = loadedUser.getOrders();
        Order firstOrder = orders.get(0);
        User userFromOrder = firstOrder.getUser();

        // Then: 1차 캐시로 같은 인스턴스
        assertSame(loadedUser, userFromOrder, "순환 참조에서도 같은 인스턴스여야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(8)
    @DisplayName("빈 컬렉션: Orders가 없는 User")
    void testEmptyCollection() throws Exception {
        // Given: Order 없는 User
        User user = new User(null, "Frank", 30);
        persister.insert(user, connection);
        connection.commit();

        // When: User 조회
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        List<Order> orders = loadedUser.getOrders();

        // Then: 빈 리스트 (null 아님)
        assertNotNull(orders);
        assertEquals(0, orders.size());
        assertTrue(orders.isEmpty());
    }

    @Test
    @org.junit.jupiter.api.Order(9)
    @DisplayName("mappedBy: 연관관계 주인 지정")
    void testMappedByOwnership() throws Exception {
        // Given: @OneToMany(mappedBy = "user")
        // mappedBy는 "Order.user 필드가 FK를 관리한다"는 의미
        User user = new User(null, "Grace", 28);
        persister.insert(user, connection);

        Order order = new Order(null, "노트북", user);
        persister.insert(order, connection);
        connection.commit();

        // When: 양방향 탐색
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        Order loadedOrder = loadedUser.getOrders().get(0);

        // Then: mappedBy 덕분에 조인 테이블 없이 FK만으로 동작
        assertEquals(user.getId(), loadedOrder.getUser().getId());

        System.out.println("✅ mappedBy: FK는 Order.user_id에만 존재");
        System.out.println("✅ 조인 테이블 없음 (성능 최적화)");
    }

    @Test
    @org.junit.jupiter.api.Order(10)
    @DisplayName("전체 시나리오: 양방향 CRUD")
    void testFullBidirectionalScenario() throws Exception {
        // 1. INSERT: User + Orders (편의 메서드)
        User user = new User(null, "Henry", 50);
        user.addOrder(new Order(null, "책상"));
        user.addOrder(new Order(null, "의자"));

        persister.insert(user, connection);
        for (Order order : user.getOrders()) {
            persister.insert(order, connection);
        }
        connection.commit();

        Long userId = user.getId();

        // 2. SELECT: User → Orders
        context.clear();
        User loadedUser = context.find(User.class, userId, entityLoader);
        assertEquals(2, loadedUser.getOrders().size());

        // 3. UPDATE: Order 추가
        Order newOrder = new Order(null, "램프");
        loadedUser.addOrder(newOrder);
        persister.insert(newOrder, connection);
        connection.commit();

        // 4. SELECT: 3개 확인
        context.clear();
        User reloadedUser = context.find(User.class, userId, entityLoader);
        assertEquals(3, reloadedUser.getOrders().size());

        // 5. 양방향 탐색 확인
        Order anyOrder = reloadedUser.getOrders().get(0);
        assertSame(reloadedUser, anyOrder.getUser(), "양방향 참조 확인");

        System.out.println("✅ 양방향 연관관계 전체 시나리오 완료!");
    }
}
