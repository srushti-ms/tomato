# Security review status

Tomato uses its existing authentication and ownership mechanisms. Security-sensitive implementation and authorization documentation have not been independently audited in this run.

An independent review is required before production deployment. Its scope should include identity and role isolation, payment event verification, sensitive data handling and deployment configuration. No security certification is claimed here.

## Request hardening

Oversized request bodies and abuse budgets are enforced in front of the security chain for the anonymous POST endpoints only (`/api/auth/register`, `/api/auth/login`, `/api/payments/webhook`, `/api/eval/actors`). Bodies are rejected with HTTP 413 and throttled requests with HTTP 429, both in the standard error envelope. Body caps are enforced from the declared Content-Length before any reading or buffering, and a counting stream aborts chunked uploads or understated lengths that cross the same cap. Request bodies are never consumed or rewritten by the filters, so payment webhook signatures still cover the exact received bytes.

Rate limiting uses a fixed-window counter in the shared Redis, keyed by request path and the servlet remote address. Forwarding headers such as X-Forwarded-For are deliberately ignored because they are client-controlled. If the real client address arrives only through a proxy header, size the thresholds for the proxy address and prefer ingress-level limiting instead.

Redis outage behavior is chosen per endpoint: registration and evaluator actor creation fail closed with the standard 503 envelope, because anonymous account creation must not run while its abuse budget cannot be enforced; login and the payment webhook fail open, because locking out authentication or dropping signed provider events during a cache outage is the worse outcome.

## Evaluator endpoint

POST /api/eval/actors creates fully usable rider, restaurant and customer accounts with valid JWTs. The feature is implemented and disabled by default: `EVALUATION_API_ENABLED` maps to `app.evaluator.enabled`, which defaults to false, and a disabled deployment answers the route with the standard 404 resource-not-found response whether or not the caller is authenticated.

Operational requirements:

- Keep `EVALUATION_API_ENABLED` unset or false in every environment except a dedicated evaluation environment. The flag must never be enabled in production, staging or shared environments.
- Deny `/api/eval/**` at the ingress (load balancer, API gateway or network ACL) in production and any environment reachable from the public internet. Treat the route as evaluator-only infrastructure, not as an application API.
- When enabled, the endpoint is anonymous and returns bearer tokens in its response body. Never log the response, place it in a shared cache, or capture it in access logs; the application itself logs only exception class names on that path, and its tests assert that token material does not appear in error responses.
- Its request budget is capped by body size, per-request actor counts and a Redis rate limit, but those bounds do not replace the ingress denial above.
