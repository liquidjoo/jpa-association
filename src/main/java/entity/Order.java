package entity;

import persistence.annotation.*;


@Table(name = "orders")
public class Order {
    @Id
    private Long id;

    @Column(name = "product_name")
    private String productName;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    public Order() {
    }

    public Order(Long id, String productName) {
        this.id = id;
        this.productName = productName;
    }

    public Order(Long id, String productName, User user) {
        this.id = id;
        this.productName = productName;
        this.user = user;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getProductName() {
        return productName;
    }

    public void setProductName(String productName) {
        this.productName = productName;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }
}
