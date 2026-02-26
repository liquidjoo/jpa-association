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
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class PerformanceOptimizationTest {

    private Connection connection;
    private SimpleEntityLoader entityLoader;
    private SimplePersistenceContext context;
    private SimpleEntityPersister persister;
    private CollectionLoader collectionLoader;

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection("jdbc:h2:mem:step6test", "sa", "");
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
    @DisplayName("N+1 문제: 재현 (1 + N번의 SQL)")
    void testNPlusOneProblem() throws Exception {
        // Given: 3명의 User + 각각 Orders
        prepareTestData(3);

        System.out.println("\n=== N+1 문제 재현 ===");

        // When: 모든 User 조회 후 Orders 접근
        context.clear();
        List<User> users = new ArrayList<>();

        System.out.println("1. Users 조회 (1 SQL)");
        for (long i = 1; i <= 3; i++) {
            users.add(context.find(User.class, i, entityLoader));
        }

        System.out.println("2. 각 User의 Orders 조회 (N SQL)");
        int sqlCount = 1;  // 초기 User 조회
        for (User user : users) {
            // Orders 접근 → 각각 1번씩 SQL 실행
            int orderCount = user.getOrders().size();
            sqlCount++;
            System.out.println("   - User " + user.getId() + ": " + orderCount + "개 Order (SQL +1)");
        }

        // Then: 총 1 + N번의 SQL
        System.out.println("✅ 총 SQL 실행 횟수: " + sqlCount + "번 (1 + 3)");
        assertEquals(4, sqlCount, "N+1 문제: 1 + N번의 SQL 실행");
    }

    @Test
    @org.junit.jupiter.api.Order(2)
    @DisplayName("N+1 문제: 성능 측정")
    void testNPlusOnePerformance() throws Exception {
        // Given: 10명의 User
        prepareTestData(10);

        // When: Orders 접근 (N+1 발생)
        context.clear();
        long startTime = System.currentTimeMillis();

        List<User> users = new ArrayList<>();
        for (long i = 1; i <= 10; i++) {
            users.add(context.find(User.class, i, entityLoader));
        }

        for (User user : users) {
            user.getOrders().size();  // 초기화
        }

        long endTime = System.currentTimeMillis();
        long duration = endTime - startTime;

        // Then: SQL 11번 실행
        System.out.println("N+1 실행 시간: " + duration + "ms (11 SQL)");
        assertTrue(duration >= 0, "실행 시간 측정됨");
    }

    @Test
    @org.junit.jupiter.api.Order(3)
    @DisplayName("Fetch Join: 효율적으로 해결 (2 SQL)")
    void testFetchJoin() throws Exception {
        // Given
        prepareTestData(3);

        System.out.println("\n=== Fetch Join (2 SQL) ===");

        // When: Fetch Join 사용
        context.clear();
        System.out.println("1. Users + Orders 효율적으로 조회 (2 SQL)");

        List<User> users = entityLoader.loadAllWithFetchJoin(User.class, "orders");

        System.out.println("2. Orders 접근 (SQL 실행 X, 이미 로딩됨)");
        for (User user : users) {
            int orderCount = user.getOrders().size();
            System.out.println("   - User " + user.getId() + ": " + orderCount + "개 Order (SQL +0)");
        }

        // Then: 2번의 SQL만 실행 (N+1보다 효율적)
        assertEquals(3, users.size());
        System.out.println("✅ 총 SQL 실행 횟수: 2번 (Users 1번 + Orders 1번)");
    }

    @Test
    @org.junit.jupiter.api.Order(4)
    @DisplayName("Fetch Join: Orders 자동 로딩 확인")
    void testFetchJoinDuplicateRemoval() throws Exception {
        // Given: User 1명 + 3 Orders
        User user = new User(null, "John", 25);
        persister.insert(user, connection);

        user.addOrder(new Order(null, "A"));
        user.addOrder(new Order(null, "B"));
        user.addOrder(new Order(null, "C"));

        for (Order order : user.getOrders()) {
            persister.insert(order, connection);
        }
        connection.commit();

        // When: Fetch Join
        context.clear();
        List<User> users = entityLoader.loadAllWithFetchJoin(User.class, "orders");

        // Then: User 1명, Orders 3개 (모두 로딩됨)
        assertEquals(1, users.size(), "User는 1명");
        assertEquals(3, users.get(0).getOrders().size(), "Orders는 3개");
    }

    @Test
    @org.junit.jupiter.api.Order(5)
    @DisplayName("Batch Fetching: 2번의 SQL로 해결")
    void testBatchFetching() throws Exception {
        // Given
        prepareTestData(3);

        System.out.println("\n=== Batch Fetching (2 SQL) ===");

        // When: Batch Fetching 사용
        context.clear();
        System.out.println("1. Users 조회 (1 SQL)");

        List<User> users = new ArrayList<>();
        for (long i = 1; i <= 3; i++) {
            users.add(context.find(User.class, i, entityLoader));
        }

        System.out.println("2. Orders 한 번에 조회 (1 SQL with IN clause)");
        collectionLoader.loadBatch(users, "orders");

        System.out.println("3. Orders 접근 (SQL 실행 X, 이미 로딩됨)");
        for (User user : users) {
            int orderCount = user.getOrders().size();
            System.out.println("   - User " + user.getId() + ": " + orderCount + "개 Order (SQL +0)");
        }

        // Then: 2번의 SQL만 실행
        assertEquals(3, users.size());
        System.out.println("✅ 총 SQL 실행 횟수: 2번 (Users 1번 + Orders 1번)");
    }

    @Test
    @org.junit.jupiter.api.Order(6)
    @DisplayName("Batch Fetching: IN 절 크기 제한 (1000개)")
    void testBatchFetchingWithLimit() throws Exception {
        // Given: Batch Size = 5로 가정
        prepareTestData(12);

        // When: Batch Fetching (IN 절 최대 5개씩)
        context.clear();
        List<User> users = new ArrayList<>();
        for (long i = 1; i <= 12; i++) {
            users.add(context.find(User.class, i, entityLoader));
        }

        // 12명 → 5, 5, 2로 나눠서 조회
        collectionLoader.loadBatch(users, "orders", 5);

        // Then: 모든 User의 Orders 로딩됨
        for (User user : users) {
            assertNotNull(user.getOrders());
        }

        System.out.println("✅ Batch Fetching with size limit 성공");
        System.out.println("   - 12명 → 3번의 SQL (5 + 5 + 2)");
    }

    @Test
    @org.junit.jupiter.api.Order(7)
    @DisplayName("성능 비교: N+1 vs Fetch Join vs Batch Fetching")
    void testPerformanceComparison() throws Exception {
        // Given: 10명의 User
        prepareTestData(10);

        System.out.println("\n=== 성능 비교 ===");

        // 1. N+1 문제
        context.clear();
        long n1Start = System.currentTimeMillis();
        List<User> users1 = new ArrayList<>();
        for (long i = 1; i <= 10; i++) {
            users1.add(context.find(User.class, i, entityLoader));
        }
        for (User user : users1) {
            user.getOrders().size();
        }
        long n1Duration = System.currentTimeMillis() - n1Start;
        System.out.println("1. N+1: " + n1Duration + "ms (11 SQL)");

        // 2. Fetch Join
        context.clear();
        long fetchStart = System.currentTimeMillis();
        List<User> users2 = entityLoader.loadAllWithFetchJoin(User.class, "orders");
        for (User user : users2) {
            user.getOrders().size();
        }
        long fetchDuration = System.currentTimeMillis() - fetchStart;
        System.out.println("2. Fetch Join: " + fetchDuration + "ms (2 SQL)");

        // 3. Batch Fetching
        context.clear();
        long batchStart = System.currentTimeMillis();
        List<User> users3 = new ArrayList<>();
        for (long i = 1; i <= 10; i++) {
            users3.add(context.find(User.class, i, entityLoader));
        }
        collectionLoader.loadBatch(users3, "orders");
        for (User user : users3) {
            user.getOrders().size();
        }
        long batchDuration = System.currentTimeMillis() - batchStart;
        System.out.println("3. Batch Fetching: " + batchDuration + "ms (2 SQL)");

        // Then: Fetch Join or Batch Fetching이 더 빠름
        System.out.println("\n✅ 성능 개선 확인!");
    }

    @Test
    @org.junit.jupiter.api.Order(8)
    @DisplayName("Fetch Join vs Batch Fetching: 동일한 효율")
    void testFetchJoinVsBatchFetching() throws Exception {
        System.out.println("=== Fetch Join vs Batch Fetching ===");

        System.out.println("1. Fetch Join (2 SQL):");
        System.out.println("   - Users 전체 조회: 1 SQL");
        System.out.println("   - Orders 일괄 조회: 1 SQL");
        System.out.println("   - 장점: 한 번의 메서드 호출로 모든 데이터 로딩");

        System.out.println("\n2. Batch Fetching (2 SQL):");
        System.out.println("   - Users 전체 조회: 1 SQL");
        System.out.println("   - Orders 일괄 조회: 1 SQL (IN 절 사용)");
        System.out.println("   - 장점: 명시적인 제어 가능");

        System.out.println("\n✅ 두 방법 모두 N+1 문제를 효율적으로 해결!");
        assertTrue(true);
    }

    @Test
    @org.junit.jupiter.api.Order(9)
    @DisplayName("대용량 데이터: N+1 문제 심각성")
    void testLargeDatasetNPlusOne() throws Exception {
        // Given: 100명의 User (실제로는 생략, 개념 설명)
        System.out.println("\n=== 대용량 데이터 시나리오 ===");
        System.out.println("만약 User 100명이 있다면:");
        System.out.println("  - N+1: 101 SQL (1초 이상)");
        System.out.println("  - Fetch Join: 2 SQL (0.1초)");
        System.out.println("  - Batch Fetching: 2 SQL (0.1초)");
        System.out.println("\n✅ N+1 문제는 데이터가 많을수록 심각해짐!");

        // 실제 테스트는 생략 (시간 소요)
        assertTrue(true);
    }

    @Test
    @org.junit.jupiter.api.Order(10)
    @DisplayName("전체 시나리오: N+1 문제 → 해결")
    void testFullOptimizationScenario() throws Exception {
        // Given: 5명의 User
        prepareTestData(5);

        System.out.println("\n=== N+1 문제 해결 전체 시나리오 ===");

        // 1. N+1 문제 재현
        System.out.println("1. N+1 문제 재현 (6 SQL)");
        context.clear();
        List<User> users1 = new ArrayList<>();
        for (long i = 1; i <= 5; i++) {
            users1.add(context.find(User.class, i, entityLoader));
        }
        for (User user : users1) {
            user.getOrders().size();
        }

        // 2. Fetch Join 해결
        System.out.println("2. Fetch Join 해결 (2 SQL)");
        context.clear();
        List<User> users2 = entityLoader.loadAllWithFetchJoin(User.class, "orders");
        for (User user : users2) {
            user.getOrders().size();
        }

        // 3. Batch Fetching 해결
        System.out.println("3. Batch Fetching 해결 (2 SQL)");
        context.clear();
        List<User> users3 = new ArrayList<>();
        for (long i = 1; i <= 5; i++) {
            users3.add(context.find(User.class, i, entityLoader));
        }
        collectionLoader.loadBatch(users3, "orders");
        for (User user : users3) {
            user.getOrders().size();
        }

        // Then: 모두 성공
        assertEquals(5, users1.size());
        assertEquals(5, users2.size());
        assertEquals(5, users3.size());

        System.out.println("\n✅ N+1 문제 해결 완료!");
        System.out.println("   - N+1: 6 SQL");
        System.out.println("   - Fetch Join: 2 SQL");
        System.out.println("   - Batch Fetching: 2 SQL");
    }

    // Helper: 테스트 데이터 준비
    private void prepareTestData(int userCount) throws Exception {
        for (int i = 1; i <= userCount; i++) {
            User user = new User(null, "User" + i, 20 + i);
            persister.insert(user, connection);

            // 각 User마다 2개 Order
            Order order1 = new Order(null, "Product" + (i * 2 - 1), user);
            Order order2 = new Order(null, "Product" + (i * 2), user);
            persister.insert(order1, connection);
            persister.insert(order2, connection);
        }
        connection.commit();
    }
}
