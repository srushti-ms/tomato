package com.tomato.dispatch;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.utility.DockerImageName;
import static org.assertj.core.api.Assertions.*;

@Testcontainers
class OfferDurationMigrationIT {
    @Container static final PostgreSQLContainer<?> pg=new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    @Test void preservesHistoricalOffersAndEnforcesNewDuration() {
        Flyway.configure().dataSource(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword())
                .target("8").load().migrate();
        var jdbc=new JdbcTemplate(new DriverManagerDataSource(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword()));
        UUID customer=UUID.randomUUID(), owner=UUID.randomUUID(), riderUser=UUID.randomUUID();
        UUID restaurant=UUID.randomUUID(), rider=UUID.randomUUID(), oldOrder=UUID.randomUUID(), newOrder=UUID.randomUUID();
        for(UUID user:new UUID[]{customer,owner,riderUser})
            jdbc.update("insert into users(id,email,role,created_at,updated_at) values (?,?,1,now(),now())",user,user+"@example.invalid");
        jdbc.update("insert into restaurant_profiles(id,user_id,restaurant_name) values (?,?,?)",restaurant,owner,"Test");
        jdbc.update("insert into rider_profiles(id,user_id) values (?,?)",rider,riderUser);
        for(UUID order:new UUID[]{oldOrder,newOrder})
            jdbc.update("insert into orders(id,customer_id,restaurant_id,status,total,created_at,updated_at) values (?,?,?,'READY',1,now(),now())",
                    order,customer,restaurant);
        UUID historical=UUID.randomUUID();
        jdbc.update("insert into rider_offers(id,order_id,rider_id,status,created_at,expires_at) values (?,?,?,'EXPIRED',now()-interval '1 hour',now()-interval '45 minutes')",
                historical,oldOrder,rider);
        Flyway.configure().dataSource(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword()).load().migrate();
        assertThat(jdbc.queryForObject("select expires_at=created_at+interval '15 minutes' from rider_offers where id=?",
                Boolean.class,historical)).isTrue();
        jdbc.update("update rider_offers set status='CANCELLED' where id=?",historical);
        assertThatThrownBy(() -> jdbc.update("insert into rider_offers(id,order_id,rider_id,status,created_at,expires_at) values (?,?,?,'PENDING',now(),now()+interval '15 minutes')",
                UUID.randomUUID(),newOrder,rider)).isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("insert into rider_offers(id,order_id,rider_id,status,created_at,expires_at) values (?,?,?,'PENDING',now(),now()+interval '30 seconds')",
                UUID.randomUUID(),newOrder,rider);
    }
}
