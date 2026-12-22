package com.ssafy.mockota.ari;

import com.ssafy.mockota.ari.AriUpdateRequest.Item;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AriRepository {

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate namedJdbc;

    public AriRepository(JdbcTemplate jdbc, NamedParameterJdbcTemplate namedJdbc) {
        this.jdbc = jdbc;
        this.namedJdbc = namedJdbc;
    }

    public Set<String> findProductCodes(Collection<String> codes) {
        return new TreeSet<>(namedJdbc.queryForList("SELECT code FROM product WHERE code IN (:codes)",
                new MapSqlParameterSource("codes", codes), String.class));
    }

    public boolean upsert(Item item, long seq) {
        return jdbc.update("""
                INSERT INTO ari (product_code, stay_date, available, rate, stop_sell, min_stay, last_seq)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (product_code, stay_date) DO UPDATE
                SET available = EXCLUDED.available, rate = EXCLUDED.rate, stop_sell = EXCLUDED.stop_sell,
                    min_stay = EXCLUDED.min_stay, last_seq = EXCLUDED.last_seq
                WHERE ari.last_seq < EXCLUDED.last_seq
                """, item.productCode(), item.stayDate(), item.available(), item.rate(), item.stopSell(),
                item.minStay(), seq) == 1;
    }

    public void activateProducts(Collection<String> codes) {
        namedJdbc.update("UPDATE product SET active = true WHERE code IN (:codes) AND NOT active",
                new MapSqlParameterSource("codes", codes));
    }

    public List<ProductAri> findByDate(LocalDate stayDate) {
        return jdbc.query("""
                SELECT p.code, p.name, p.active, a.available, a.rate, a.stop_sell, a.min_stay
                FROM product p
                LEFT JOIN ari a ON a.product_code = p.code AND a.stay_date = ?
                ORDER BY p.code
                """, (rs, i) -> new ProductAri(
                        rs.getString("code"),
                        rs.getString("name"),
                        rs.getBoolean("active"),
                        rs.getObject("available", Integer.class),
                        rs.getObject("rate", Long.class),
                        rs.getObject("stop_sell", Boolean.class),
                        rs.getObject("min_stay", Integer.class)),
                stayDate);
    }

    public record ProductAri(String productCode, String name, boolean active, Integer available, Long rate,
            Boolean stopSell, Integer minStay) {
    }
}
