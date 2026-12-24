package com.tomato.dispatch.service;





import com.tomato.dispatch.service.*;
import com.tomato.dispatch.repository.*;
import com.tomato.dispatch.entity.*;
import com.tomato.dispatch.dto.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DispatchPublisher {
    private final DispatchStore store;
    private final DispatchStream stream;
    public DispatchPublisher(DispatchStore store,DispatchStream stream) { this.store=store; this.stream=stream; }
    @Transactional
    public void publishDue() {
        for(var id:store.lockPublishDue()) {
            var job=store.lockJob(id).orElseThrow();
            stream.publish(id);
            // Republish if the stream or its pending entry is lost before processing.
            store.state(id,"QUEUED",store.now().plusSeconds(30),job.retries());
        }
    }
}
