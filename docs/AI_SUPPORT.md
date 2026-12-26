# AI support

POST `/api/support/ask` and `/api/support/chat` accept a customer message and an optional orderId. A specific order question needs an ID. Previous-order questions select the authenticated customer's latest order from PostgreSQL, even if a different ID was supplied.

```json
{"message":"Why is my order delayed?","orderId":"00000000-0000-0000-0000-000000000001"}
```

The response uses the standard success envelope with answer and orderId. Intent selection is deterministic. The service retrieves order and tracking data before selecting facts. Groq and Gemini generate a JSON answer from those facts, and the service checks the answer against the supplied sentences.

DeliveryDelayClassifier returns a waiting stage, evidence and a causeConfirmed flag. It identifies payment, restaurant acceptance, preparation, assignment, pickup or delivery stages from current state. It does not establish a root cause or claim that a delay occurred. Missing evidence produces INSUFFICIENT_DATA. No eligible-rider reason can be inferred merely from an unassigned order.

Set AI_PROVIDER to groq or gemini and configure the corresponding model and key. Transient 502, 503 and 504 responses are retried once. Rate limits, timeouts and invalid responses are surfaced without retry. The test suite uses mocked provider calls. Live availability requires manual verification.

See [AI flow](../diagrams/ai-support-flow.mmd).