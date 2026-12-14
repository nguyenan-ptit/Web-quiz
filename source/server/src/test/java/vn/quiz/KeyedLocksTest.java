package vn.quiz;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.*;
import org.junit.jupiter.api.*;

@DisplayName("Người 1 - Khóa theo phòng")
@Timeout(10)
class KeyedLocksTest {

  final KeyedLocks locks = new KeyedLocks();

  @Test
  void cungPhongPhaiChoNhau() throws Exception {
    CountDownLatch started = new CountDownLatch(1),
      entered = new CountDownLatch(1);
    var lease = locks.acquire("A");
    Thread t = new Thread(() -> {
      started.countDown();
      try (var l = locks.acquire("A")) {
        entered.countDown();
      }
    });
    t.start();
    assertTrue(started.await(2, TimeUnit.SECONDS));
    assertFalse(entered.await(150, TimeUnit.MILLISECONDS));
    lease.close();
    assertTrue(entered.await(2, TimeUnit.SECONDS));
    t.join();
  }

  @Test
  void khacPhongKhongChoNhau() throws Exception {
    try (var lease = locks.acquire("A")) {
      CountDownLatch entered = new CountDownLatch(1);
      Thread t = new Thread(() -> {
        try (var l = locks.acquire("B")) {
          entered.countDown();
        }
      });
      t.start();
      assertTrue(entered.await(2, TimeUnit.SECONDS));
      t.join();
    }
  }

  @Test
  void nhieuLuongKhongMatCapNhat() throws Exception {
    int[] n = { 0 };
    Thread[] ts = new Thread[8];
    for (int i = 0; i < ts.length; i++) {
      ts[i] = new Thread(() -> {
        for (int k = 0; k < 500; k++) try (var l = locks.acquire("A")) {
          n[0]++;
        }
      });
      ts[i].start();
    }
    for (Thread t : ts) t.join();
    assertEquals(4000, n[0]);
  }
}
