package com.tomato.dispatch.repository;



import com.tomato.dispatch.repository.*;
import com.tomato.dispatch.entity.RiderOffer;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class DispatchStore {
    public record Job(UUID orderId, String state, Instant due, int retries) {}
    private final JdbcTemplate jdbc;
    public DispatchStore(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public Instant now() { return jdbc.queryForObject("select clock_timestamp()", (rs,n) -> instant(rs,"clock_timestamp")); }
    private static Instant instant(ResultSet rs,String name) throws SQLException {
        return rs.getObject(name,OffsetDateTime.class).toInstant();
    }
    private static Job job(ResultSet rs,int n) throws SQLException {
        return new Job(rs.getObject("order_id",UUID.class),rs.getString("state"),instant(rs,"next_attempt_at"),rs.getInt("retry_count"));
    }
    private static RiderOffer offer(ResultSet rs,int n) throws SQLException {
        return new RiderOffer(rs.getObject("id",UUID.class),rs.getObject("order_id",UUID.class),
            rs.getObject("rider_id",UUID.class),rs.getString("status"),instant(rs,"created_at"),instant(rs,"expires_at"));
    }
    public void enqueue(UUID id) {
        jdbc.update("insert into dispatch_jobs(order_id,state,next_attempt_at) values (?,'WAITING',clock_timestamp()) on conflict do nothing",id);
    }
    public Optional<Job> lockJob(UUID id) {
        return jdbc.query("select * from dispatch_jobs where order_id=? for update",DispatchStore::job,id).stream().findFirst();
    }
    public List<UUID> lockPublishDue() {
        return jdbc.query("select order_id from dispatch_jobs where state in ('WAITING','QUEUED') and next_attempt_at<=clock_timestamp() order by next_attempt_at limit 20 for update skip locked",
            (rs,n) -> rs.getObject(1,UUID.class));
    }
    public List<UUID> expiredDue() {
        return jdbc.query("select order_id from dispatch_jobs where state='OFFERED' and next_attempt_at<=clock_timestamp() order by next_attempt_at limit 100",
            (rs,n) -> rs.getObject(1,UUID.class));
    }
    public void state(UUID id,String state,Instant due,int retries) {
        jdbc.update("update dispatch_jobs set state=?,next_attempt_at=?,retry_count=?,updated_at=clock_timestamp() where order_id=?",
            state,Timestamp.from(due),retries,id);
    }
    public Set<UUID> attempted(UUID orderId) {
        return new HashSet<>(jdbc.query("select rider_id from rider_offers where order_id=?",
            (rs,n) -> rs.getObject(1,UUID.class),orderId));
    }
    public RiderOffer createOffer(UUID orderId,UUID riderId,Instant now) {
        UUID id=UUID.randomUUID();
        // PostgreSQL timestamps have microsecond precision.
        now=now.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        Instant expires=now.plusSeconds(15 * 60);
        jdbc.update("insert into rider_offers(id,order_id,rider_id,status,created_at,expires_at) values (?,?,?,'PENDING',?,?)",
            id,orderId,riderId,Timestamp.from(now),Timestamp.from(expires));
        return new RiderOffer(id,orderId,riderId,"PENDING",now,expires);
    }
    public Optional<RiderOffer> findPending(UUID orderId) {
        return jdbc.query("select * from rider_offers where order_id=? and status='PENDING'",DispatchStore::offer,orderId).stream().findFirst();
    }
    public Optional<RiderOffer> findOffer(UUID id) {
        return jdbc.query("select * from rider_offers where id=?",DispatchStore::offer,id).stream().findFirst();
    }
    public List<RiderOffer> offers(UUID riderId) {
        return jdbc.query("select * from rider_offers where rider_id=? order by created_at desc limit 100",DispatchStore::offer,riderId);
    }
    public void respond(UUID id,String status,Instant now) {
        int changed=jdbc.update("update rider_offers set status=?,responded_at=? where id=? and status='PENDING'",
            status,Timestamp.from(now),id);
        if(changed!=1) throw new IllegalStateException("Offer state changed");
    }
    public void cancelPending(UUID orderId,Instant now) {
        jdbc.update("update rider_offers set status='CANCELLED',responded_at=? where order_id=? and status='PENDING'",
            Timestamp.from(now),orderId);
    }
}
