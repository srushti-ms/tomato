package com.tomato.dispatch.service;




import com.tomato.dispatch.entity.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class DispatchStream {
    private static final String STREAM="tomato:dispatch:stream", GROUP="tomato-dispatch";
    private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(DispatchStream.class);
    private final StringRedisTemplate redis;
    private final String consumer="worker-"+UUID.randomUUID();
    private volatile boolean groupReady;
    public DispatchStream(StringRedisTemplate redis) { this.redis=redis; }

    private void ensureGroup() {
        if(groupReady) return;
        try {
            redis.execute((RedisCallback<String>) c -> c.streamCommands().xGroupCreate(
                STREAM.getBytes(StandardCharsets.UTF_8),GROUP,ReadOffset.from("0-0"),true));
        } catch(RuntimeException e) {
            boolean exists=false;
            for(Throwable t=e;t!=null;t=t.getCause())
                if(t.getMessage()!=null && t.getMessage().contains("BUSYGROUP")) { exists=true; break; }
            if(!exists) throw e;
        }
        groupReady=true;
    }
    public void publish(UUID orderId) {
        redis.<String,String>opsForStream().add(STREAM,Map.of("type","order.ready","orderId",orderId.toString(),"version","1"));
    }
    // A single consumer group owns this stream. Database processing is idempotent.
    public void poll(DispatchService service) {
        try {
            ensureGroup();
            var ops=redis.<String,String>opsForStream();
            var pending=ops.pending(STREAM,GROUP,Range.unbounded(),100);
            var abandoned=new ArrayList<RecordId>();
            if(pending!=null) for(var message:pending)
                if(message.getElapsedTimeSinceLastDelivery().compareTo(Duration.ofSeconds(30))>=0)
                    abandoned.add(message.getId());
            if(!abandoned.isEmpty())
                for(var record:ops.claim(STREAM,GROUP,consumer,Duration.ofSeconds(30),abandoned.toArray(RecordId[]::new)))
                    handle(record,service);
            var records=ops.read(Consumer.from(GROUP,consumer),StreamReadOptions.empty().count(20),
                    StreamOffset.create(STREAM,ReadOffset.lastConsumed()));
            if(records!=null) for(var record:records) handle(record,service);
        } catch(RuntimeException e) {
            groupReady=false;
            throw e;
        }
    }
    private void handle(MapRecord<String,String,String> record,DispatchService service) {
        UUID id;
        try {
            if(!"order.ready".equals(record.getValue().get("type")) || !"1".equals(record.getValue().get("version")))
                throw new IllegalArgumentException();
            id=UUID.fromString(record.getValue().get("orderId"));
        } catch(RuntimeException invalid) {
            acknowledge(record);
            return;
        }
        // process returns only after the transaction commits. Failures remain pending.
        try {
            service.process(id);
            acknowledge(record);
        } catch (RuntimeException e) {
            log.error(
                    "Failed to process dispatch message. orderId={}, recordId={}",
                    id,
                    record.getId(),
                    e
            );
        }
    }
    private void acknowledge(MapRecord<String,String,String> record) {
        var ops=redis.<String,String>opsForStream();
        ops.acknowledge(STREAM,GROUP,record.getId());
        ops.delete(STREAM,record.getId());
    }
}
