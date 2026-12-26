package com.tomato.support.ai;

import com.tomato.support.dto.SupportDtos.OrderContext;
import java.util.Map;

public interface AiProvider {
    enum Topic { HELP, STATUS, PAYMENT, RESTAURANT, ITEMS, RIDER, ETA, CANCELLATION, CREATED, SUMMARY, AMOUNT, COUNT, DELAY, HISTORY }
    String answer(String message, OrderContext context, Map<Topic, String> facts);
}