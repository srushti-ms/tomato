package com.tomato.dispatch.service;





import com.tomato.dispatch.service.*;
import com.tomato.dispatch.repository.*;
import com.tomato.dispatch.entity.*;
import com.tomato.dispatch.dto.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name="tomato.dispatch.worker-enabled", havingValue="true", matchIfMissing=true)
public class DispatchScheduler {
    private static final Logger log=LoggerFactory.getLogger(DispatchScheduler.class);
    private final DispatchPublisher publisher;
    private final DispatchStream stream;
    private final DispatchService service;
    private final DispatchStore store;
    public DispatchScheduler(DispatchPublisher publisher,DispatchStream stream,DispatchService service,DispatchStore store) {
        this.publisher=publisher; this.stream=stream; this.service=service; this.store=store;
    }
    @Scheduled(fixedDelayString="${tomato.dispatch.poll-ms:1000}",initialDelayString="${tomato.dispatch.poll-ms:1000}")
    public void tick() {
        try { publisher.publishDue(); } catch(RuntimeException e) { log.warn("Dispatch publication failed; durable jobs will retry"); }
        try { stream.poll(service); } catch(RuntimeException e) { log.warn("Dispatch stream processing failed; pending messages will be recovered"); }
        try {
            for(var id:store.expiredDue()) service.expire(id);
        } catch(RuntimeException e) { log.warn("Dispatch offer expiration will be retried"); }
    }
}
