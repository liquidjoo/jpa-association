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

import static org.junit.jupiter.api.Assertions.*;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class ManyToOneTest {

    private Connection connection;
    private SimpleEntityLoader entityLoader;
    private SimplePersistenceContext context;
    private SimpleEntityPersister persister;

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection("jdbc:h2:mem:manytoonetest", "sa", "");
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
    @DisplayName("@ManyToOne: FK 값 저장 확인")
    void testManyToOneFKSave() throws Exception {
        // Given: User 생성
        User user = new User(null, "John", 25);
        persister.insert(user, connection);
        connection.commit();

        // When: Order에 User 설정 후 저장
        Order order = new Order(null, "책", user);
        persister.insert(order, connection);
        connection.commit();

        // Then: DB에 FK 저장됨
        ResultSet rs = connection.createStatement().executeQuery(
                "SELECT user_id FROM orders WHERE id = " + order.getId()
        );
        rs.next();
        assertEquals(user.getId(), (Long) rs.getLong("user_id"), "FK가 올바르게 저장되어야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(2)
    @DisplayName("@ManyToOne: FK가 null인 경우")
    void testManyToOneNullFK() throws Exception {
        // Given: User 없는 Order
        Order order = new Order(null, "무료샘플");
        order.setUser(null);

        // When: 저장
        persister.insert(order, connection);
        connection.commit();

        // Then: FK는 null
        ResultSet rs = connection.createStatement().executeQuery(
                "SELECT user_id FROM orders WHERE id = " + order.getId()
        );
        rs.next();
        rs.getLong("user_id");
        assertTrue(rs.wasNull(), "FK가 null이어야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(3)
    @DisplayName("@ManyToOne: 여러 Order가 같은 User 참조")
    void testMultipleOrdersSameUser() throws Exception {
        // Given: 1명의 User
        User user = new User(null, "Jane", 30);
        persister.insert(user, connection);

        // When: 3개 Order가 같은 User 참조
        Order order1 = new Order(null, "펜", user);
        Order order2 = new Order(null, "노트", user);
        Order order3 = new Order(null, "지우개", user);

        persister.insert(order1, connection);
        persister.insert(order2, connection);
        persister.insert(order3, connection);
        connection.commit();

        // Then: 모든 Order가 같은 user_id
        ResultSet rs = connection.createStatement().executeQuery(
                "SELECT user_id FROM orders WHERE id IN (" +
                        order1.getId() + "," + order2.getId() + "," + order3.getId() + ")"
        );

        while (rs.next()) {
            assertEquals(user.getId(), (Long) rs.getLong("user_id"));
        }
    }

    @Test
    @org.junit.jupiter.api.Order(4)
    @DisplayName("@ManyToOne: FK 업데이트")
    void testManyToOneFKUpdate() throws Exception {
        // Given: Order → User1
        User user1 = new User(null, "Alice", 28);
        User user2 = new User(null, "Bob", 35);
        persister.insert(user1, connection);
        persister.insert(user2, connection);

        Order order = new Order(null, "키보드", user1);
        persister.insert(order, connection);
        connection.commit();

        // When: Order → User2로 변경
        context.clear();
        Order loadedOrder = context.find(Order.class, order.getId(), entityLoader);
        loadedOrder.setUser(user2);

        context.flush(connection, persister);
        connection.commit();

        // Then: FK 업데이트됨
        ResultSet rs = connection.createStatement().executeQuery(
                "SELECT user_id FROM orders WHERE id = " + order.getId()
        );
        rs.next();
        assertEquals(user2.getId(), (Long) rs.getLong("user_id"));
    }

    @Test
    @org.junit.jupiter.api.Order(5)
    @DisplayName("@JoinColumn: 명시한 컬럼명 사용")
    void testJoinColumnName() throws Exception {
        // Given: @JoinColumn(name = "user_id")
        User user = new User(null, "Charlie", 40);
        persister.insert(user, connection);

        Order order = new Order(null, "마우스", user);
        persister.insert(order, connection);
        connection.commit();

        // When: DB 조회
        ResultSet rs = connection.createStatement().executeQuery(
                "SELECT * FROM orders WHERE id = " + order.getId()
        );
        rs.next();

        // Then: user_id 컬럼 존재
        Long userId = rs.getLong("user_id");
        assertEquals(user.getId(), userId, "@JoinColumn(name)이 적용되어야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(6)
    @DisplayName("연관관계 조회: Order 조회 시 User도 조회됨")
    void testAssociationLoad() throws Exception {
        // Given
        User user = new User(null, "David", 45);
        persister.insert(user, connection);

        Order order = new Order(null, "모니터", user);
        persister.insert(order, connection);
        connection.commit();

        // When: Order 조회
        context.clear();
        Order loadedOrder = context.find(Order.class, order.getId(), entityLoader);

        // Then: User도 설정되어 있음
        assertNotNull(loadedOrder);
        assertNotNull(loadedOrder.getUser(), "연관된 User가 설정되어야 함");
    }

    @Test
    @org.junit.jupiter.api.Order(7)
    @DisplayName("연관관계 탐색: Order -> User 탐색")
    void testAssociationNavigation() throws Exception {
        // Given
        User user = new User(null, "Eve", 25);
        persister.insert(user, connection);

        Order order = new Order(null, "스피커", user);
        persister.insert(order, connection);
        connection.commit();

        // When: Order 조회 후 User 접근
        context.clear();
        Order loadedOrder = context.find(Order.class, order.getId(), entityLoader);
        User loadedUser = loadedOrder.getUser();

        // Then: User 정보 접근 가능
        assertNotNull(loadedUser);
        assertEquals("Eve", loadedUser.getName());
        assertEquals(25, loadedUser.getAge());
    }

}
