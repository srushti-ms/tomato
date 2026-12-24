package com.tomato.payment.repository;



import com.tomato.payment.repository.*;
import com.tomato.payment.entity.*;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface PaymentWebhookEventRepository extends JpaRepository<PaymentWebhookEvent, String> {
    @Modifying
    @Query(value="""
        INSERT INTO payment_webhook_events(event_id, order_id, event_type, amount_minor, outcome)
        VALUES (:id, :orderId, :type, :amount, :outcome)
        ON CONFLICT (event_id) DO NOTHING
        """, nativeQuery=true)
    int claim(@Param("id") String id, @Param("orderId") UUID orderId, @Param("type") String type,
              @Param("amount") long amount, @Param("outcome") String outcome);
}
