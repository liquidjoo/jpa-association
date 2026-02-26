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
import java.sql.ResultSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class CascadeOrphanRemovalTest {
    private Connection connection;
    private SimpleEntityLoader entityLoader;
    private SimplePersistenceContext context;
    private SimpleEntityPersister persister;
    private CollectionLoader collectionLoader;

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection("jdbc:h2:mem:step5test", "sa", "");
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
    @DisplayName("Cascade PERSIST: User 저장 시 Orders도 저장")
    void testCascadePersist() throws Exception {
        // Given: User + Orders (아직 미저장)
        User user = new User(null, "John", 25);
        user.addOrder(new Order(null, "책"));
        user.addOrder(new Order(null, "펜"));

        // When: User만 persist (Cascade!)
        persister.clearVisited();
        persister.insert(user, connection);
        connection.commit();

        // Then: User와 Orders 모두 저장됨
        assertNotNull(user.getId());
        assertNotNull(user.getOrders().get(0).getId());
        assertNotNull(user.getOrders().get(1).getId());

        // DB 확인
        ResultSet rs = connection.createStatement().executeQuery("SELECT COUNT(*) FROM orders");
        rs.next();
        assertEquals(2, rs.getInt(1), "2개 Order가 저장되어야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(2)
    @DisplayName("Cascade PERSIST: 3단계 재귀 (User → Orders)")
    void testCascadePersistRecursive() throws Exception {
        // Given: User + 3 Orders
        User user = new User(null, "Jane", 30);
        user.addOrder(new Order(null, "키보드"));
        user.addOrder(new Order(null, "마우스"));
        user.addOrder(new Order(null, "모니터"));

        // When: User persist (재귀적으로 모두 저장)
        persister.clearVisited();
        persister.insert(user, connection);
        connection.commit();

        // Then: 모두 ID 생성됨
        assertNotNull(user.getId());
        assertEquals(3, user.getOrders().size());
        user.getOrders().forEach(order -> assertNotNull(order.getId()));

        // DB 확인
        ResultSet rs = connection.createStatement().executeQuery("SELECT COUNT(*) FROM orders");
        rs.next();
        assertEquals(3, rs.getInt(1));
    }

    @Test
    @org.junit.jupiter.api.Order(3)
    @DisplayName("Cascade REMOVE: User 삭제 시 Orders도 삭제")
    void testCascadeRemove() throws Exception {
        // Given: User + Orders 저장
        User user = new User(null, "Alice", 28);
        user.addOrder(new Order(null, "상품1"));
        user.addOrder(new Order(null, "상품2"));

        persister.clearVisited();
        persister.insert(user, connection);
        connection.commit();

        Long userId = user.getId();
        List<Long> orderIds = user.getOrders().stream()
                .map(Order::getId)
                .collect(java.util.stream.Collectors.toList());

        // When: User 삭제 (Cascade REMOVE)
        context.clear();
        User loadedUser = context.find(User.class, userId, entityLoader);
        context.remove(loadedUser);
        context.flush(connection, persister);
        connection.commit();

        // Then: Orders도 삭제됨
        ResultSet rs = connection.createStatement().executeQuery("SELECT COUNT(*) FROM orders");
        rs.next();
        assertEquals(0, rs.getInt(1), "모든 Order가 삭제되어야 함");

        // 개별 확인
        context.clear();
        for (Long orderId : orderIds) {
            Order order = entityLoader.load(Order.class, orderId);
            assertNull(order, "Order가 삭제되어야 함");
        }
    }

    @Test
    @org.junit.jupiter.api.Order(4)
    @DisplayName("orphanRemoval: 컬렉션에서 제거 시 DB 삭제")
    void testOrphanRemoval() throws Exception {
        // Given: User + 3 Orders
        User user = new User(null, "Bob", 35);
        user.addOrder(new Order(null, "A"));
        user.addOrder(new Order(null, "B"));
        user.addOrder(new Order(null, "C"));

        persister.clearVisited();
        persister.insert(user, connection);
        connection.commit();

        // When: Order 하나 제거
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);

        List<Order> orders = loadedUser.getOrders();
        Order removed = orders.remove(0);  // 첫 번째 제거

        context.flush(connection, persister);
        connection.commit();

        // Then: DB에서도 삭제됨
        ResultSet rs = connection.createStatement().executeQuery("SELECT COUNT(*) FROM orders");
        rs.next();
        assertEquals(2, rs.getInt(1), "2개만 남아야 함");

        // 삭제된 Order 확인
        context.clear();
        Order deletedOrder = entityLoader.load(Order.class, removed.getId());
        assertNull(deletedOrder, "삭제된 Order는 null이어야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(5)
    @DisplayName("orphanRemoval vs Cascade REMOVE 차이")
    void testOrphanRemovalVsCascadeRemove() throws Exception {
        System.out.println("\n=== orphanRemoval vs Cascade REMOVE ===");

        // Given
        User user = new User(null, "Charlie", 40);
        user.addOrder(new Order(null, "Order1"));
        user.addOrder(new Order(null, "Order2"));
        user.addOrder(new Order(null, "Order3"));

        persister.clearVisited();
        persister.insert(user, connection);
        connection.commit();

        // Scenario 1: orphanRemoval (컬렉션에서 제거)
        System.out.println("1. orphanRemoval: 컬렉션에서 제거 → DB 삭제");
        context.clear();
        User loadedUser1 = context.find(User.class, user.getId(), entityLoader);
        loadedUser1.getOrders().remove(0);

        context.flush(connection, persister);
        connection.commit();

        ResultSet rs1 = connection.createStatement().executeQuery("SELECT COUNT(*) FROM orders");
        rs1.next();
        assertEquals(2, rs1.getInt(1));
        System.out.println("   → 2개 남음");

        // Scenario 2: Cascade REMOVE (부모 삭제)
        System.out.println("2. Cascade REMOVE: 부모 삭제 → 자식도 삭제");
        context.clear();
        User loadedUser2 = context.find(User.class, user.getId(), entityLoader);
        context.remove(loadedUser2);
        context.flush(connection, persister);
        connection.commit();

        ResultSet rs2 = connection.createStatement().executeQuery("SELECT COUNT(*) FROM orders");
        rs2.next();
        assertEquals(0, rs2.getInt(1));
        System.out.println("   → 0개 (모두 삭제)");

        System.out.println("\n✅ 차이점:");
        System.out.println("   - orphanRemoval: 컬렉션 제거 → 삭제");
        System.out.println("   - Cascade REMOVE: 부모 삭제 → 삭제");
    }

    @Test
    @org.junit.jupiter.api.Order(6)
    @DisplayName("Cascade 무한 루프 방지: visitedEntities")
    void testCascadeInfiniteLoopPrevention() throws Exception {
        // Given: 양방향 관계
        User user = new User(null, "David", 45);
        Order order = new Order(null, "테스트");

        user.addOrder(order);  // user ↔ order 양방향 설정

        // When: Cascade PERSIST (무한 루프 위험!)
        persister.clearVisited();
        persister.insert(user, connection);
        connection.commit();

        // Then: 정상 동작 (visitedEntities로 추적)
        assertNotNull(user.getId());
        assertNotNull(order.getId());

        System.out.println("✅ visitedEntities로 무한 루프 방지 성공");
    }

    @Test
    @org.junit.jupiter.api.Order(7)
    @DisplayName("Cascade + orphanRemoval 함께 사용")
    void testCascadeWithOrphanRemoval() throws Exception {
        // Given: User + Orders (Cascade + orphanRemoval 모두 설정)
        User user = new User(null, "Eve", 25);
        user.addOrder(new Order(null, "Item1"));
        user.addOrder(new Order(null, "Item2"));

        // Cascade PERSIST
        persister.clearVisited();
        persister.insert(user, connection);
        connection.commit();

        // Then: 2개 저장됨
        ResultSet rs1 = connection.createStatement().executeQuery("SELECT COUNT(*) FROM orders");
        rs1.next();
        assertEquals(2, rs1.getInt(1));

        // orphanRemoval: 1개 제거
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        loadedUser.getOrders().remove(0);

        context.flush(connection, persister);
        connection.commit();

        // Then: 1개 남음
        ResultSet rs2 = connection.createStatement().executeQuery("SELECT COUNT(*) FROM orders");
        rs2.next();
        assertEquals(1, rs2.getInt(1));

        // Cascade REMOVE: User 삭제 → 남은 Order도 삭제
        context.clear();
        User userToDelete = context.find(User.class, user.getId(), entityLoader);
        context.remove(userToDelete);
        context.flush(connection, persister);
        connection.commit();

        // Then: 0개
        ResultSet rs3 = connection.createStatement().executeQuery("SELECT COUNT(*) FROM orders");
        rs3.next();
        assertEquals(0, rs3.getInt(1));
    }

    @Test
    @org.junit.jupiter.api.Order(8)
    @DisplayName("Cascade: 부분 저장 (일부만 Cascade)")
    void testCascadePartialSave() throws Exception {
        // Given: User + 일부 Order만 Cascade
        User user = new User(null, "Frank", 30);
        user.addOrder(new Order(null, "Cascaded1"));
        user.addOrder(new Order(null, "Cascaded2"));

        // When: Cascade PERSIST
        persister.clearVisited();
        persister.insert(user, connection);
        connection.commit();

        // Then: 모두 저장됨
        ResultSet rs = connection.createStatement().executeQuery("SELECT COUNT(*) FROM orders");
        rs.next();
        assertEquals(2, rs.getInt(1));
    }

    @Test
    @org.junit.jupiter.api.Order(9)
    @DisplayName("orphanRemoval: 여러 개 동시 제거")
    void testOrphanRemovalMultiple() throws Exception {
        // Given: User + 5 Orders
        User user = new User(null, "Grace", 28);
        for (int i = 1; i <= 5; i++) {
            user.addOrder(new Order(null, "Order" + i));
        }

        persister.clearVisited();
        persister.insert(user, connection);
        connection.commit();

        // When: 3개 제거
        context.clear();
        User loadedUser = context.find(User.class, user.getId(), entityLoader);
        List<Order> orders = loadedUser.getOrders();

        orders.remove(0);
        orders.remove(0);
        orders.remove(0);

        context.flush(connection, persister);
        connection.commit();

        // Then: 2개 남음
        ResultSet rs = connection.createStatement().executeQuery("SELECT COUNT(*) FROM orders");
        rs.next();
        assertEquals(2, rs.getInt(1));
    }

    @Test
    @org.junit.jupiter.api.Order(10)
    @DisplayName("전체 시나리오: Cascade + orphanRemoval")
    void testFullCascadeOrphanRemovalScenario() throws Exception {
        System.out.println("\n=== Cascade + orphanRemoval 전체 시나리오 ===");

        // 1. Cascade PERSIST
        System.out.println("1. Cascade PERSIST: User + 3 Orders 한 번에 저장");
        User user = new User(null, "Henry", 50);
        user.addOrder(new Order(null, "책상"));
        user.addOrder(new Order(null, "의자"));
        user.addOrder(new Order(null, "램프"));

        persister.clearVisited();
        persister.insert(user, connection);
        connection.commit();

        Long userId = user.getId();

        // 2. orphanRemoval
        System.out.println("2. orphanRemoval: 1개 제거");
        context.clear();
        User loadedUser = context.find(User.class, userId, entityLoader);
        loadedUser.getOrders().remove(0);

        context.flush(connection, persister);
        connection.commit();

        ResultSet rs1 = connection.createStatement().executeQuery("SELECT COUNT(*) FROM orders");
        rs1.next();
        assertEquals(2, rs1.getInt(1));

        // 3. Cascade REMOVE
        System.out.println("3. Cascade REMOVE: User 삭제 → 남은 Orders도 삭제");
        context.clear();
        User userToDelete = context.find(User.class, userId, entityLoader);
        context.remove(userToDelete);
        context.flush(connection, persister);
        connection.commit();

        ResultSet rs2 = connection.createStatement().executeQuery("SELECT COUNT(*) FROM orders");
        rs2.next();
        assertEquals(0, rs2.getInt(1));

        System.out.println("✅ 전체 시나리오 완료!");
    }
}
