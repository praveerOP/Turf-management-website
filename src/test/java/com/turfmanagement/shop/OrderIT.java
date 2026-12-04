package com.turfmanagement.shop;

import com.turfmanagement.IntegrationTest;
import com.turfmanagement.common.ConflictException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderIT extends IntegrationTest {

    static final long FOOTBALL = 1L;   // $25.00
    static final long DRINK = 5L;      // $3.50

    @Autowired OrderService orders;
    @Autowired EquipmentService equipment;

    @Test
    void billIsComputedFromDatabasePricesWithTax() {
        OrderResponse o = orders.create(order(new CreateOrderRequest.Line(FOOTBALL, 1), new CreateOrderRequest.Line(DRINK, 3),
                new CreateOrderRequest.Line(DRINK, 1)));

        assertThat(o.items()).hasSize(2); // duplicate lines merged
        assertThat(o.subtotal()).isEqualByComparingTo("39.00");   // 25 + 4 x 3.50
        assertThat(o.tax()).isEqualByComparingTo("3.90");
        assertThat(o.totalAmount()).isEqualByComparingTo("42.90");
        assertThat(stock(DRINK)).isEqualTo(6);
    }

    @Test
    void concurrentBuyersNeverOversell() throws Exception {
        jdbc.update("update equipment set stock = 5 where id = ?", FOOTBALL);
        int buyers = 20;
        CountDownLatch go = new CountDownLatch(1);
        int ok = 0, soldOut = 0;
        try (ExecutorService pool = Executors.newFixedThreadPool(buyers)) {
            List<Future<OrderResponse>> results = new ArrayList<>();
            for (int i = 0; i < buyers; i++) {
                results.add(pool.submit(() -> {
                    go.await();
                    return orders.create(order(new CreateOrderRequest.Line(FOOTBALL, 1)));
                }));
            }
            go.countDown();
            for (Future<OrderResponse> r : results) {
                try {
                    r.get();
                    ok++;
                } catch (ExecutionException e) {
                    assertThat(e.getCause()).isInstanceOf(ConflictException.class);
                    soldOut++;
                }
            }
        }
        assertThat(ok).isEqualTo(5);
        assertThat(soldOut).isEqualTo(15);
        assertThat(stock(FOOTBALL)).isZero();
    }

    @Test
    void orderIsAllOrNothing() {
        assertThatThrownBy(() -> orders.create(order(new CreateOrderRequest.Line(FOOTBALL, 2),
                new CreateOrderRequest.Line(DRINK, 11))))
                .isInstanceOf(ConflictException.class);
        assertThat(stock(FOOTBALL)).isEqualTo(10); // first line's decrement was rolled back
        assertThat(jdbc.queryForObject("select count(*) from customer_order", Integer.class)).isZero();
    }

    @Test
    void cancellingRestoresStockOnce() {
        OrderResponse o = orders.create(order(new CreateOrderRequest.Line(FOOTBALL, 4)));
        assertThat(stock(FOOTBALL)).isEqualTo(6);

        orders.cancel(o.id(), "buyer@example.com");
        assertThat(stock(FOOTBALL)).isEqualTo(10);
        assertThatThrownBy(() -> orders.cancel(o.id(), "buyer@example.com")).isInstanceOf(ConflictException.class);
        assertThat(stock(FOOTBALL)).isEqualTo(10);
    }

    @Test
    void catalogIsCachedInRedisAndEvictedWhenStockChanges() {
        String key = "cache:equipment::SimpleKey []";
        assertThat(redis.hasKey(key)).isFalse();
        equipment.listAll();
        assertThat(redis.hasKey(key)).isTrue();

        orders.create(order(new CreateOrderRequest.Line(FOOTBALL, 3)));
        assertThat(redis.hasKey(key)).isFalse(); // evicted after commit

        int cachedStock = equipment.listAll().stream().filter(e -> e.id() == FOOTBALL).findFirst().orElseThrow().stock();
        assertThat(cachedStock).isEqualTo(7);    // re-read from Postgres, not stale
    }

    private int stock(long id) {
        return jdbc.queryForObject("select stock from equipment where id = ?", Integer.class, id);
    }

    private static CreateOrderRequest order(CreateOrderRequest.Line... lines) {
        return new CreateOrderRequest("Buyer " + UUID.randomUUID(), "buyer@example.com", "5551234567", List.of(lines));
    }

}
