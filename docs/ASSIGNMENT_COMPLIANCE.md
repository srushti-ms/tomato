# Assignment compliance

This matrix describes the supplied assignment. G1 and G2 are interpreted as the workload and simulator respectively because the prompt does not define those labels separately.

| Requirement | Status | Evidence and remaining work |
|---|---|---|
| M1 roles and login | PARTIAL | Existing AuthController and auth tests; independent security verification outstanding |
| M2 order lifecycle | IMPLEMENTED AND VERIFIED | OrderService, OrderStatus, OrderManagementIT |
| M3 rider location | IMPLEMENTED AND VERIFIED | RiderService, RiderGeoStore, RiderTrackingIT; client must send five-second pings |
| M4 dispatch | IMPLEMENTED AND VERIFIED | DispatchService, DispatchStore, V9, DispatchIntegrationIT and isolated workload |
| M5 tracking | PARTIAL | TrackingStreamService and journal tests; both terminal-state HTTP regressions fail |
| M6 payments | PARTIAL | PaymentService and PaymentIntegrationIT cover business flow; signature review remains independent |
| M7 support | IMPLEMENTED BUT NOT VERIFIED | Both routes and delay-stage classifier implemented; provider calls tested with mocks only |
| G1 workload | IMPLEMENTED AND VERIFIED | DispatchLoadSimulation, measured results in TESTING.md |
| G2 simulator | IMPLEMENTED AND VERIFIED | Same configurable simulator; 300-order and 200-order variants both passed with 100 riders |
| Evaluator actors | NOT IMPLEMENTED | POST /api/eval/actors is absent; flag alone has no effect |
| Rider offers | IMPLEMENTED AND VERIFIED | GET returns top-level offers with offer_id and order_id; DispatchIntegrationIT |
| Order and rider routes | IMPLEMENTED AND VERIFIED | OrderManagementIT, RiderTrackingIT and DispatchIntegrationIT |
| Webhook contract | PARTIAL | PaymentDtos and PaymentController implement the body; independent signature verification remains outstanding |
| OpenAPI | PARTIAL | Generated paths and methods tested; per-operation authorization and examples need independent review |
| Deployment | IMPLEMENTED BUT NOT VERIFIED | Deployment guide provided; no live deployment performed |

The exact evaluator actor contract and a successful terminal SSE completion are outstanding. No claim of full evaluator compliance is made. See [API](API.md), [testing](TESTING.md) and [deployment](DEPLOYMENT.md).