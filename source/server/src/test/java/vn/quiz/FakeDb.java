package vn.quiz;

import java.lang.reflect.Proxy;
import java.sql.*;
import java.util.*;
import java.util.function.Function;
import org.springframework.jdbc.core.*;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.*;

/** Database giả: mỗi câu SELECT được trả dữ liệu dựng sẵn, mỗi câu ghi được lưu lại để kiểm tra. */
class FakeDb extends JdbcTemplate {

  record Write(String sql, List<Object> args) {}

  private record Rule(String fragment, Function<Object[], ?> answer) {}

  final List<Write> writes = new ArrayList<>();
  private final Deque<Rule> rules = new ArrayDeque<>();
  private final Map<String, Integer> affected = new HashMap<>();

  /** Quy tắc khai báo sau được ưu tiên hơn. */
  FakeDb on(String fragment, Object value) {
    return answer(fragment, args -> value);
  }

  FakeDb answer(String fragment, Function<Object[], ?> answer) {
    rules.push(new Rule(flat(fragment), answer));
    return this;
  }

  FakeDb affects(String fragment, int rows) {
    affected.put(fragment, rows);
    return this;
  }

  List<Write> writes(String fragment) {
    return writes
      .stream()
      .filter(w -> w.sql().contains(fragment))
      .toList();
  }

  boolean wrote(String fragment) {
    return !writes(fragment).isEmpty();
  }

  static Map<String, Object> row(Object... kv) {
    Map<String, Object> m = new LinkedHashMap<>();
    for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
    return m;
  }

  static TransactionTemplate tx() {
    return new TransactionTemplate() {
      @Override
      public <T> T execute(TransactionCallback<T> action) {
        return action.doInTransaction((TransactionStatus) new SimpleTransactionStatus());
      }
    };
  }

  private static String flat(String sql) {
    return sql.replaceAll("\\s+", " ").trim();
  }

  @SuppressWarnings("unchecked")
  private <T> T find(String sql, Object... args) {
    String s = flat(sql);
    for (Rule r : rules) if (s.contains(r.fragment())) return (T) r.answer().apply(args);
    throw new AssertionError("Chưa khai báo dữ liệu cho SQL: " + s);
  }

  private <T> List<T> list(String sql, Object... args) {
    return new ArrayList<>(this.<List<T>>find(sql, args));
  }

  @Override
  public int update(String sql, Object... args) {
    String s = flat(sql);
    writes.add(new Write(s, Arrays.asList(args)));
    return affected
      .entrySet()
      .stream()
      .filter(e -> s.contains(e.getKey()))
      .map(Map.Entry::getValue)
      .findFirst()
      .orElse(1);
  }

  @Override
  public List<Map<String, Object>> queryForList(String sql, Object... args) {
    return list(sql, args);
  }

  @Override
  public <T> List<T> queryForList(String sql, Class<T> type, Object... args) {
    return list(sql, args);
  }

  @Override
  public <T> T queryForObject(String sql, Class<T> type) {
    return find(sql);
  }

  @Override
  public <T> T queryForObject(String sql, Class<T> type, Object... args) {
    return find(sql, args);
  }

  @Override
  public Map<String, Object> queryForMap(String sql, Object... args) {
    return find(sql, args);
  }

  @Override
  public <T> List<T> query(String sql, RowMapper<T> mapper, Object... args) {
    List<T> out = new ArrayList<>();
    for (Map<String, Object> r : this.<Map<String, Object>>list(sql, args)) {
      try {
        out.add(mapper.mapRow(resultSet(r), out.size()));
      } catch (SQLException e) {
        throw new AssertionError(e);
      }
    }
    return out;
  }

  @Override
  public <T> List<T> query(String sql, RowMapper<T> mapper) {
    return query(sql, mapper, new Object[0]);
  }

  @Override
  public void query(String sql, RowCallbackHandler handler, Object... args) {
    for (Map<String, Object> r : this.<Map<String, Object>>list(sql, args)) {
      try {
        handler.processRow(resultSet(r));
      } catch (SQLException e) {
        throw new AssertionError(e);
      }
    }
  }

  private static ResultSet resultSet(Map<String, Object> row) {
    return (ResultSet) Proxy.newProxyInstance(
      FakeDb.class.getClassLoader(),
      new Class<?>[] { ResultSet.class },
      (p, m, a) -> {
        Object key = a[0];
        if (key instanceof String && !row.containsKey(key)) throw new AssertionError(
          "Thiếu cột " + key
        );
        Object v =
          key instanceof Integer i ? new ArrayList<>(row.values()).get(i - 1) : row.get(key);
        return switch (m.getName()) {
          case "getLong" -> v == null ? 0L : ((Number) v).longValue();
          case "getInt" -> v == null ? 0 : ((Number) v).intValue();
          case "getDouble" -> v == null ? 0.0 : ((Number) v).doubleValue();
          case "getBoolean" -> Boolean.TRUE.equals(v);
          default -> v;
        };
      }
    );
  }
}
